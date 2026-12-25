package com.pxl.txt2voice

import android.Manifest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pxl.txt2voice.data.AppSettings
import com.pxl.txt2voice.ui.AppRoot
import com.pxl.txt2voice.ui.theme.Txt2VoiceTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ImportStatus(
    val running: Boolean = false,
    val label: String = "",
    val error: String? = null,
    val importedId: String? = null,
)

/** 导入动作由 Activity 触发、在应用级作用域执行，界面只需观察结果。 */
object ImportBus {
    private val _status = MutableStateFlow(ImportStatus())
    val status = _status.asStateFlow()

    fun submit(uri: Uri, name: String) {
        if (_status.value.running) return
        _status.value = ImportStatus(running = true, label = name)
        AppContainer.scope.launch {
            runCatching { AppContainer.books.import(uri) }
                .onSuccess { _status.value = ImportStatus(importedId = it.book.id) }
                .onFailure { _status.value = ImportStatus(error = it.message ?: "导入失败") }
        }
    }

    fun consume() {
        _status.value = ImportStatus()
    }
}

class MainActivity : ComponentActivity() {

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) ImportBus.submit(uri, uri.lastPathSegment?.substringAfterLast('/') ?: "TXT 文件")
    }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        AppContainer.scope.launch { AppContainer.books.ensureLoaded() }

        setContent {
            val settings by AppContainer.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            Txt2VoiceTheme(darkTheme = isSystemInDarkTheme()) {
                AppRoot(settings = settings, openPicker = { picker.launch(arrayOf("text/plain", "text/*")) })
            }
        }
    }
}
