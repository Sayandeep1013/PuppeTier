@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.pptier.remote

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pptier.remote.ui.AskingDialog
import com.pptier.remote.ui.ConnectScreen
import com.pptier.remote.ui.RemoteScreen
import com.pptier.remote.ui.theme.PPTierTheme

class MainActivity : ComponentActivity() {
    private val vm: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The phone must not fall asleep mid-talk.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { PPTierTheme { App(vm) } }
    }

    override fun onResume() {
        super.onResume()
        // Back from Android's "install unknown apps" setting or the install dialog: the updater carries on.
        vm.updater.onResume(this)
        // PuppeTier can stay open in the background for days, so look for a new version here too (every few hours at most).
        vm.updater.checkQuietly()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Volume down = next, volume up = back: present without looking at the phone.
        if (vm.volumeKeysActive && (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                vm.send(if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) "next" else "back")
            }
            return true
        }
        // Bluetooth presentation clickers paired to the phone send these keys.
        if (vm.onRemote) {
            val cmd = when (event.keyCode) {
                KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_MEDIA_NEXT -> "next"
                KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "back"
                else -> null
            }
            if (cmd != null) {
                // Holding the key down and letting it go again belong to the same press.
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) vm.send(cmd)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }
}

@Composable
fun App(vm: RemoteViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.messages.collect { msg ->
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(msg)
        }
    }
    // Looking for laptops costs battery: only while the app is on screen.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.onFront() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.onBackground() }
    // Back from the keyboard or Wi-Fi screens returns to the laptop list instead of closing the app.
    BackHandler(enabled = ui.screen == Screen.Keyboard || ui.screen == Screen.Connect) { vm.openHome() }
    val motion = MaterialTheme.motionScheme
    // Content stays clear of the status bar, navigation bar and camera cutout in every orientation.
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        AnimatedContent(
            targetState = ui.screen,
            transitionSpec = {
                (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.92f)) togetherWith
                    fadeOut(motion.fastEffectsSpec())
            },
            label = "screen",
        ) { screen ->
            when (screen) {
                Screen.Connect -> ConnectScreen(ui, vm, padding)
                Screen.Remote -> RemoteScreen(ui, vm, padding)
                Screen.Home -> com.pptier.remote.ui.HomeScreen(vm, padding)
                Screen.Keyboard -> com.pptier.remote.ui.BluetoothScreen(vm, padding)
            }
        }
    }
    if (ui.screen == Screen.Home || ui.screen == Screen.Connect) AskingDialog(vm)
}
