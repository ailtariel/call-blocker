package dev.callguard

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import java.io.File
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class ProviderError(message: String) : IOException(message)

class PhoneBlock(context: Context) {
    private val prefs = context.getSharedPreferences("provider", Context.MODE_PRIVATE)
    private val cache = context.cacheDir
    private val storage = Storage.get(context)
    private val base = if (BuildConfig.DEBUG) "https://phoneblock.net/pb-test/api" else "https://phoneblock.net/phoneblock/api"
    private val access = ProtectedToken(prefs, "phoneblock")
    val configured get() = access.configured
    fun saveToken(input: String) = access.saveToken(input)

    private fun <T> request(path: String, timeout: Int, read: (java.io.InputStream) -> T): T {
        val connection = URL("$base/$path").openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = timeout
            connection.readTimeout = timeout
            connection.useCaches = false
            connection.setRequestProperty("Authorization", "Bearer ${access.read() ?: throw ProviderError("请先配置 PhoneBlock 令牌")}")
            connection.setRequestProperty("User-Agent", "call-blocker/${BuildConfig.VERSION_NAME}")
            when (connection.responseCode) {
                200 -> return connection.inputStream.use(read)
                401, 403 -> throw ProviderError("PhoneBlock 拒绝访问，请核对令牌和环境")
                429 -> throw ProviderError("PhoneBlock 已限制查询频率")
                else -> throw ProviderError("PhoneBlock 未能提供数据（HTTP ${connection.responseCode}）")
            }
        } finally {
            connection.disconnect()
        }
    }

    fun lookup(number: String, threshold: Int): Decision {
        var block = false
        request("check-prefix?sha1=${prefix(number)}&format=json", 850) { input ->
            parse(input, false) {
                if (it.blocks(number, threshold)) block = true
            }
        }
        return if (block) Decision(Verdict.SPAM, "PhoneBlock 在线") else Decision(Verdict.PASS)
    }

    fun sync() {
        val previous = storage.feed("pb")
        val now = System.currentTimeMillis()
        val full = previous.version == 0L
        val stamp = if (full) "full" else "incremental"
        val interval = (if (full) 31L else 1L) * 86_400_000
        if (now - prefs.getLong(stamp, 0) < interval ||
            now - previous.updated < 86_400_000L) throw ProviderError("未到同步间隔，全量每月一次，增量每天一次")
        val file = File.createTempFile("numbers", ".json", cache)
        try {
            val since = if (full) "" else "&since=${previous.version}"
            request("blocklist?format=json$since", 20000) { input ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(65536)
                    var size = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        size += n
                        if (size > 128L * 1024 * 1024) throw ProviderError("号码库文件超过 128 MB")
                        out.write(buffer, 0, n)
                    }
                }
            }
            storage.update("pb", full) { add ->
                val version = file.inputStream().use { parse(it, true, add) }
                if (version < previous.version) throw ProviderError("服务器数据版本早于本地版本")
                version
            }
            check(prefs.edit().putLong(stamp, now).commit()) { "同步成功，但无法保存同步时间" }
        } finally {
            if (!file.delete()) android.util.Log.w("call blocker", "Cannot remove temporary feed")
        }
    }

    private fun parse(input: java.io.InputStream, bulk: Boolean, add: (Reputation) -> Unit): Long {
        var version = 0L
        var found = false
        JsonReader(input.bufferedReader()).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "version" -> version = reader.nextLong()
                    "numbers" -> {
                        found = true
                        reader.beginArray()
                        while (reader.hasNext()) add(reader.entry())
                        reader.endArray()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            if (reader.peek() != JsonToken.END_DOCUMENT || !found || (bulk && version <= 0))
                throw ProviderError("PhoneBlock 数据不完整")
        }
        return version
    }

    private fun JsonReader.entry(): Reputation {
        var number = ""
        var votes = 0
        var rating = ""
        var white = false
        var black = false
        var archived = false
        beginObject()
        while (hasNext()) {
            when (nextName()) {
                "phone" -> number = nextString()
                "votes" -> votes = nextInt()
                "rating" -> rating = nextString()
                "whiteListed" -> white = nextBoolean()
                "blackListed" -> black = nextBoolean()
                "archived" -> archived = nextBoolean()
                else -> skipValue()
            }
        }
        endObject()
        if (!number.startsWith("+") || number.length !in 2..16 || number.drop(1).any { it !in '0'..'9' })
            throw ProviderError("PhoneBlock 号码格式错误")
        return Reputation(number, votes, rating, white, black, archived)
    }
}
