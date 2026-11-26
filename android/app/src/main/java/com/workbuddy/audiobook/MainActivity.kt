package com.workbuddy.audiobook

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.workbuddy.audiobook.ui.AppRoot
import java.io.File

class MainActivity : ComponentActivity(), UiBridge {

    private val vm: AppViewModel by viewModels()
    private var pendingTag = ""

    private val imageLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            uri?.let { vm.onPickedImage(it) }
        }

    private val openLauncher: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { vm.onPickedImport(it) }
        }

    private val createZipLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            uri?.let { vm.onDocumentCreated(it, pendingTag) }
        }

    private val createMdLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
            uri?.let { vm.onDocumentCreated(it, pendingTag) }
        }

    private val permissionLauncher: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            vm.onRecordPermissionResult(result.values.all { it })
        }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            vm.onAudioEvent(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            // 沉浸式：内容延伸到状态栏下方，状态栏透明 + 深色图标
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = Color.TRANSPARENT
            WindowCompat.getInsetsController(window, window.decorView)?.isAppearanceLightStatusBars = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }

            vm.bridge = this
            val filter = IntentFilter(AudioService.EVENT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(receiver, filter)
            }

            onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    when {
                        vm.sheet.value != SheetState.None -> vm.dismissSheet()
                        vm.confirm.value != null -> vm.dismissConfirm()
                        vm.cloudProgress.value?.running == false -> vm.dismissProgress()
                        vm.screen != Screen.SHELF -> vm.back()
                        else -> {
                            isEnabled = false
                            onBackPressedDispatcher.onBackPressed()
                            isEnabled = true
                        }
                    }
                }
            })

            setContent { AppRoot(vm) }
        } catch (e: Throwable) {
            showFatal(e)
        }
    }

    private fun showFatal(e: Throwable) {
        try { File(filesDir, "crash.txt").writeText(Log.getStackTraceString(e)) } catch (_: Exception) {}
        setContentView(TextView(this).apply {
            text = "启动失败：${e.message}\n\n详细堆栈已保存到 crash.txt，请反馈给开发者。"
            setTextColor(Color.parseColor("#2C3E50"))
            textSize = 15f
            setPadding(60, 120, 60, 60)
        })
    }

    override fun onDestroy() {
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    // ---------- UiBridge ----------

    override fun pickImage() {
        try { imageLauncher.launch("image/*") } catch (e: Exception) { vm.toast("无法打开相册") }
    }

    override fun createDocument(name: String, mime: String, tag: String) {
        pendingTag = tag
        try {
            if (mime == "text/markdown") createMdLauncher.launch(name)
            else createZipLauncher.launch(name)
        } catch (e: Exception) {
            vm.toast("无法打开系统文件选择器：${e.message}")
        }
    }

    override fun openDocument() {
        try { openLauncher.launch(arrayOf("*/*")) } catch (e: Exception) { vm.toast("无法打开文件选择器") }
    }

    override fun requestRecordPermissions() {
        val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions += Manifest.permission.POST_NOTIFICATIONS
        }
        try {
            permissionLauncher.launch(permissions.toTypedArray())
        } catch (e: Exception) {
            vm.toast("无法申请权限：${e.message}")
        }
    }
}
