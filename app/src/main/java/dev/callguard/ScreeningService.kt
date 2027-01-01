package dev.callguard

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract.PhoneLookup
import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

fun Context.contactsGranted() = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

private data class Result(val action: Action?, val reason: String)

class ScreeningService : CallScreeningService() {
    private val main = Handler(Looper.getMainLooper())

    companion object {
        private val pool = Executors.newFixedThreadPool(3)
        private const val DEADLINE_MS = 3200L
    }

    override fun onScreenCall(call: Call.Details) {
        if (call.callDirection != Call.Details.DIRECTION_INCOMING) return
        val done = AtomicBoolean()
        val handle = call.handle
        val raw = handle?.takeIf { it.scheme == "tel" }?.schemeSpecificPart?.takeIf { it.isNotBlank() }
        val time = call.creationTimeMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
        fun finish(result: Result) {
            if (!done.compareAndSet(false, true)) return
            val response = CallResponse.Builder()
            when (result.action) {
                Action.REJECT -> response.setDisallowCall(true).setRejectCall(true)
                Action.SILENT -> response.setSilenceCall(true)
                else -> Unit
            }
            respondToCall(call, response.build())
            val message = "${result.action?.label ?: "放行"}  ·  ${result.reason}"
            pool.execute {
                try {
                    Storage.get(this).log(Event(time, message, raw))
                } catch (e: Exception) {
                    Log.e("call blocker", "Cannot write screening history: ${e.javaClass.simpleName}")
                }
            }
        }
        // Telecom expects one response within five seconds even if provider or contacts stall.
        val timeout = Runnable { finish(Result(null, "筛选超时，交由系统处理")) }
        main.postDelayed(timeout, DEADLINE_MS)
        pool.execute {
            if (done.get()) return@execute
            val result = try {
                screen(handle, done)
            } catch (e: ProviderError) {
                Result(null, e.message ?: "号码库查询失败")
            } catch (e: java.io.IOException) {
                Result(null, "联网查询失败，未拦截")
            } catch (e: LinkageError) {
                Log.e("call blocker", "Native engine unavailable: ${e.javaClass.simpleName}")
                Result(null, "规则引擎无法加载")
            } catch (e: Exception) {
                Log.e("call blocker", "Screening failed: ${e.javaClass.simpleName}")
                Result(null, "筛选未完成，请检查权限和配置")
            }
            main.post {
                main.removeCallbacks(timeout)
                finish(result)
            }
        }
    }

    private fun screen(handle: Uri?, done: AtomicBoolean): Result {
        if (handle?.scheme != "tel") return Result(null, "无可用电话号码")
        val db = Storage.get(this)
        val config = db.config()
        val profile = config.current
        val number = profile.callerNumbers(handle.schemeSpecificPart).singleOrNull()
            ?: return Result(null, "短号或归属不明，交由系统处理")
        val granted = contactsGranted()
        if (deferToSystem()) return Result(null, "遵循系统勿扰策略")
        val contact = granted && (profile.contacts || profile.online) && isContact(handle)
        if (done.get()) return Result(null, "已超时")
        var decision = config.screen(number, contact) { db.match(number, profile.votes) }
        if (decision.verdict == Verdict.QUERY && !done.get()) {
            decision = PhoneBlock(this).lookup(number, profile.votes)
        }
        val action = profile.action.takeIf { decision.verdict.blocked }
        return Result(action, "${profile.name} · ${decision.detail}")
    }

    private fun deferToSystem(): Boolean {
        val manager = getSystemService(NotificationManager::class.java)
        return when (manager.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_ALL -> false
            // An early rejection prevents Android from registering the first call
            // for the repeat-caller exception, even when matchesCallFilter returns false.
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> true
            NotificationManager.INTERRUPTION_FILTER_ALARMS, NotificationManager.INTERRUPTION_FILTER_NONE -> false
            else -> true
        }
    }

    private fun isContact(handle: Uri): Boolean {
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(handle.schemeSpecificPart))
        return contentResolver.query(uri, arrayOf(PhoneLookup._ID), null, null, null)?.use { it.moveToFirst() }
            ?: error("Contacts unavailable")
    }
}
