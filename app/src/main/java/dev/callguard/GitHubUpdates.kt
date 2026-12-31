package dev.callguard

import android.content.Context
import android.content.pm.PackageManager
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

private const val REPOSITORY = "ailtariel/call-blocker"
internal const val API = "https://api.github.com/repos/$REPOSITORY"
private const val WEB = "https://github.com/$REPOSITORY"

internal fun compareVersions(left: String, right: String): Int {
    fun segments(value: String) = value.trim().removePrefix("v").removePrefix("V")
        .split('.', '-').map { it.takeWhile { ch -> ch in '0'..'9' }.toLongOrNull() ?: 0L }
    val a = segments(left)
    val b = segments(right)
    for (i in 0 until maxOf(a.size, b.size)) {
        val order = (a.getOrNull(i) ?: 0L).compareTo(b.getOrNull(i) ?: 0L)
        if (order != 0) return order
    }
    return 0
}

internal data class Asset(val name: String, val url: String, val digest: String? = null)
internal data class Update(val version: String, val page: String?, val notes: String,
                           val apk: Asset?, val checksum: Asset?) {
    val available get() = page != null || apk != null
}

internal fun selectUpdate(current: String, tag: String, draft: Boolean, prerelease: Boolean,
                          page: String, notes: String, assets: List<Asset>): Update? {
    if (draft || prerelease) return null
    val version = tag.trim().removePrefix("v").removePrefix("V")
    require(version.matches(Regex("[0-9][0-9A-Za-z._-]{0,100}"))) { "Invalid release version" }
    if (compareVersions(current, version) >= 0) return null
    val apk = assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
    val checksum = apk?.let { file -> assets.find { it.name == file.name + ".sha256" } }
    return Update(version, page.takeIf { it.startsWith("$WEB/releases/") }, notes, apk, checksum)
}

internal class UpdateFailure(val messageId: Int) : IOException()

internal class GitHubUpdates(private val context: Context) {
    val token = ProtectedToken(context.getSharedPreferences("github-updates", Context.MODE_PRIVATE), "github-updates")

    fun check(): Update? {
        val json = request("$API/releases/latest", false) { JSONObject(it.bufferedReader().readText()) }
        val list = json.optJSONArray("assets")
        val assets = buildList {
            for (i in 0 until (list?.length() ?: 0)) {
                val item = list?.optJSONObject(i) ?: continue
                val name = item.optString("name")
                val apiUrl = item.optString("url")
                val browser = item.optString("browser_download_url")
                val link = when {
                    apiUrl.startsWith("$API/releases/assets/") -> apiUrl
                    browser.startsWith("$WEB/releases/download/") -> browser
                    else -> continue
                }
                add(Asset(name, link, item.optString("digest").takeIf { it.startsWith("sha256:") }?.substringAfter(':')))
            }
        }
        return selectUpdate(BuildConfig.VERSION_NAME, json.getString("tag_name"), json.optBoolean("draft"),
            json.optBoolean("prerelease"), json.optString("html_url"), json.optString("body"), assets)
    }

    private fun <T> request(link: String, asset: Boolean, read: (InputStream) -> T): T {
        check(BuildConfig.ENABLE_APP_UPDATE)
        var url = URL(link)
        repeat(5) {
            require(url.protocol == "https" && url.userInfo == null && url.port in listOf(-1, 443))
            val connection = url.openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 15000
                connection.readTimeout = 30000
                connection.setRequestProperty("Accept", if (asset) "application/octet-stream" else "application/vnd.github+json")
                // Asset downloads may redirect to signed storage URLs. Never forward credentials.
                if (url.host == "api.github.com" && url.path.startsWith("/repos/$REPOSITORY/")) {
                    token.read()?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
                }
                when (connection.responseCode) {
                    200 -> return connection.inputStream.use(read)
                    301, 302, 303, 307, 308 -> url = URL(url, connection.getHeaderField("Location") ?: throw IOException())
                    401 -> throw UpdateFailure(R.string.update_unauthorized)
                    403, 429 -> throw UpdateFailure(R.string.update_denied)
                    404 -> throw UpdateFailure(R.string.update_missing)
                    else -> throw IOException("HTTP ${connection.responseCode}")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }

    fun download(update: Update): File {
        check(BuildConfig.ENABLE_APP_UPDATE)
        val asset = requireNotNull(update.apk)
        val directory = File(context.cacheDir, "app-updates")
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create APK cache")
        val cached = File(directory, "callguard-${update.version}.apk")
        val expected = asset.digest ?: update.checksum?.let { checksum ->
            request(checksum.url, true) { it.bufferedReader().readLine()?.trim()?.take(64).orEmpty() }
        }
        if (cached.isFile && valid(cached, update.version, expected)) return cached
        val temp = File.createTempFile("release-", ".apk", directory)
        try {
            request(asset.url, true) { input -> temp.outputStream().use { input.copyTo(it) } }
            if (!valid(temp, update.version, expected)) throw UpdateFailure(R.string.update_invalid)
            if (!temp.renameTo(cached)) throw IOException("Cannot save APK")
            return cached
        } finally {
            if (temp.exists() && !temp.delete()) android.util.Log.w("CallGuard", "Cannot remove incomplete update")
        }
    }

    @Suppress("DEPRECATION")
    private fun valid(file: File, version: String, digest: String?): Boolean {
        if (digest != null) {
            val hash = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { stream ->
                val buffer = ByteArray(65536)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    hash.update(buffer, 0, n)
                }
            }
            if (!hash.digest().joinToString("") { "%02x".format(it) }.equals(digest, true)) return false
        }
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val candidate = pm.getPackageArchiveInfo(file.path, flags) ?: return false
        val installed = pm.getPackageInfo(context.packageName, flags)
        val signers = installed.signingInfo?.apkContentsSigners?.toSet() ?: return false
        return candidate.packageName == context.packageName && candidate.versionName == version &&
            candidate.longVersionCode > installed.longVersionCode && signers.isNotEmpty() &&
            candidate.signingInfo?.apkContentsSigners?.toSet() == signers
    }
}
