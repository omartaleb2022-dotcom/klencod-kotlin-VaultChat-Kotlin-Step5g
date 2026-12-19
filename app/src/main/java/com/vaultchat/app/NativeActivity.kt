package com.vaultchat.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.vaultchat.app.ui.*
import com.vaultchat.app.notifications.AppVisibility
import com.vaultchat.app.ui.theme.VaultTheme

/** نقطة دخول النسخة الأصلية (Compose). تتوسع مع كل خطوة تحويل. */
class NativeActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onStart() {
        super.onStart()
        AppVisibility.onActivityStarted()
        vm.setForeground(true)
    }
    override fun onStop() {
        AppVisibility.onActivityStopped()
        vm.setForeground(false)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        enableEdgeToEdge()
        setContent {
            VaultTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val screen by vm.screen.collectAsState()
                    val toast by vm.toast.collectAsState()
                    LaunchedEffect(toast) {
                        toast?.let { Toast.makeText(this@NativeActivity, it, Toast.LENGTH_LONG).show(); vm.toastShown() }
                    }
                    when (val s = screen) {
                        Screen.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        Screen.Auth -> AuthScreen(vm)
                        is Screen.Verify -> VerifyScreen(vm, s.email)
                        Screen.Home -> HomeScreen(vm)
                        is Screen.Chat -> ChatScreen(vm, s.peer)
                        Screen.Search -> SearchScreen(vm)
                        is Screen.Profile -> ProfileScreen(vm, s.peer, s.from)
                        is Screen.StatusViewer -> StatusViewerScreen(vm, s.owner)
                    }
                }
            }
        }
    }
}
