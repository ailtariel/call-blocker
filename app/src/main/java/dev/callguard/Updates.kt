package dev.callguard

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*

internal class Updates(app: Application) : AndroidViewModel(app) {
    private val source = GitHubUpdates(app)
    var pending by mutableStateOf<Update?>(null)
        private set
    var prompt by mutableStateOf(false)
    var working by mutableStateOf(false)
        private set
    var configured by mutableStateOf(source.token.configured)
        private set
    private var firstCheck = true
    private var nextCheck = 0L

    private fun message(id: Int) {
        Toast.makeText(getApplication(), id, Toast.LENGTH_LONG).show()
    }

    private fun run(automatic: Boolean, errorId: Int, action: suspend () -> Unit) {
        if (!BuildConfig.ENABLE_APP_UPDATE || working) return
        working = true
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("CallGuard", "Update operation failed: ${e.javaClass.simpleName}")
                if (!automatic) message((e as? UpdateFailure)?.messageId ?: errorId)
            } finally {
                working = false
            }
        }
    }

    suspend fun schedule() {
        while (currentCoroutineContext().isActive) {
            val wait = nextCheck - SystemClock.elapsedRealtime()
            if (wait > 0) delay(wait)
            if (working) {
                delay(1000)
                continue
            }
            nextCheck = SystemClock.elapsedRealtime() + 60 * 60 * 1000L
            run(true, R.string.update_check_failed) {
                try {
                    checkNow(true)
                } catch (e: java.io.IOException) {
                    if (e is UpdateFailure) throw e
                    delay(1500)
                    checkNow(true)
                }
            }
        }
    }

    private suspend fun checkNow(automatic: Boolean) {
        pending = withContext(Dispatchers.IO) { source.check() }
        if (automatic) {
            if (firstCheck && pending != null) prompt = true
            firstCheck = false
        } else {
            message(if (pending == null) R.string.update_current else R.string.update_available)
        }
    }

    fun check() = run(false, R.string.update_check_failed) { checkNow(false) }

    fun setToken(token: String) = run(false, R.string.update_token_failed) {
        withContext(Dispatchers.IO) { source.token.saveToken(token) }
        configured = source.token.configured
        pending = null
        message(R.string.update_saved)
    }

    fun install() = run(false, R.string.update_install_failed) {
        val app = getApplication<Application>()
        val release = requireNotNull(pending)
        val intent = if (release.apk == null) {
            Intent(Intent.ACTION_VIEW, Uri.parse(requireNotNull(release.page)))
        } else {
            val apk = withContext(Dispatchers.IO) { source.download(release) }
            val uri = FileProvider.getUriForFile(app, app.packageName + ".fileprovider", apk)
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        prompt = false
    }
}

@Composable internal fun UpdatePrompt(updates: Updates) {
    val release = updates.pending ?: return
    if (!updates.prompt) return
    AlertDialog(
        onDismissRequest = { if (!updates.working) updates.prompt = false },
        title = { Text(stringResource(R.string.update_version, release.version)) },
        text = { Text(release.notes.take(360).ifBlank { stringResource(R.string.update_available) }) },
        confirmButton = {
            TextButton(onClick = { updates.prompt = false }, enabled = !updates.working) {
                Text(stringResource(R.string.update_later))
            }
        },
        dismissButton = {
            Button(onClick = updates::install, enabled = !updates.working && release.available) {
                Text(stringResource(if (updates.working) R.string.update_busy else R.string.update_install))
            }
        }
    )
}

@Composable internal fun About(updates: Updates) {
    val pending = updates.pending
    var edit by remember { mutableStateOf(false) }
    Panel {
        Title("静筛 · CallGuard")
        Text(stringResource(R.string.update_installed, BuildConfig.VERSION_NAME))
        if (pending != null) Note(stringResource(R.string.update_version, pending.version))
        Button(onClick = { if (pending == null) updates.check() else updates.install() },
            enabled = !updates.working && pending?.available != false) {
            Text(when {
                updates.working -> stringResource(R.string.update_busy)
                pending != null -> stringResource(R.string.update_install)
                else -> stringResource(R.string.update_check)
            })
        }
        Note(stringResource(R.string.update_description))
    }
    Panel {
        Title(stringResource(R.string.update_access))
        Note(stringResource(R.string.update_token_note))
        Row {
            TextButton(onClick = { edit = true }, enabled = !updates.working) {
                Text(stringResource(if (updates.configured) R.string.update_replace else R.string.update_add))
            }
            if (updates.configured) TextButton(onClick = { updates.setToken("") }, enabled = !updates.working) {
                Text(stringResource(R.string.update_remove))
            }
        }
    }
    if (edit) {
        var value by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { edit = false }, title = { Text(stringResource(R.string.update_access)) },
            text = {
                OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("GitHub · Contents: Read") }, visualTransformation = PasswordVisualTransformation())
            },
            confirmButton = {
                TextButton(onClick = { updates.setToken(value); edit = false }, enabled = value.isNotBlank() && !updates.working) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = { TextButton(onClick = { edit = false }) { Text(stringResource(android.R.string.cancel)) } })
    }
}
