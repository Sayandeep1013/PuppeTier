@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.pptier.remote.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pptier.remote.R
import com.pptier.remote.RemoteViewModel
import com.pptier.remote.bt.BluetoothKeyboard
import com.pptier.remote.bt.BluetoothKeyboard.Status

@Composable
fun BluetoothScreen(vm: RemoteViewModel, contentPadding: PaddingValues) {
    val status by vm.bt.status.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.bt.start() }
    val motion = MaterialTheme.motionScheme

    AnimatedContent(
        targetState = status is Status.Connected,
        transitionSpec = { (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.92f)) togetherWith fadeOut() },
        label = "bt",
    ) { connected ->
        val s = status
        if (connected && s is Status.Connected) BtRemote(vm, s.host, contentPadding) else BtHome(vm, s, contentPadding)
    }
}

// ---------------------------------------------------------------- home: get connected

@Composable
private fun BtHome(vm: RemoteViewModel, status: Status, contentPadding: PaddingValues) {
    val colors = MaterialTheme.colorScheme
    val hosts by vm.bt.hosts.collectAsStateWithLifecycle()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.bt.start() }
    val enable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.bt.start() }
    val laptops = hosts.filter { it.isComputer }.ifEmpty { hosts }
    var showGuide by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(8.dp))
        IdleMorphingBlob(size = 140.dp, color = colors.primaryContainer) {
            Icon(painterResource(R.drawable.ic_bluetooth), null, tint = colors.onPrimaryContainer, modifier = Modifier.size(54.dp))
        }
        Text("Control your slides", style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
        Text(
            "Your phone works like a wireless clicker. No Wi-Fi and nothing to install on the laptop.",
            style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
        )

        when (status) {
            Status.Unsupported -> InfoCard(
                "This phone can't act as a Bluetooth clicker.",
                "You can still control slides with PPTier for Windows over Wi-Fi.",
                action = "Use PPTier for Windows", onAction = vm::openWifi,
            )
            Status.NeedsPermission -> InfoCard(
                "Allow Bluetooth",
                "PPTier needs Bluetooth permission to act as a clicker for your laptop.",
                action = "Allow", onAction = { permission.launch(vm.bt.permissions()) },
            )
            Status.BluetoothOff -> InfoCard(
                "Bluetooth is off",
                "Turn it on to connect to your laptop.",
                action = "Turn on Bluetooth", onAction = { enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
            )
            Status.Starting -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LoadingIndicator(Modifier.size(40.dp))
                Text("Getting Bluetooth ready…", style = MaterialTheme.typography.titleMedium)
            }
            is Status.Failed -> InfoCard("Something's in the way", status.message, action = "Try again", onAction = vm.bt::start)
            is Status.Ready, is Status.Connecting, is Status.Connected -> {
                val connecting = (status as? Status.Connecting)?.host?.address
                if (laptops.isNotEmpty()) {
                    Text("Your laptops", style = MaterialTheme.typography.labelLarge, color = colors.primary, modifier = Modifier.fillMaxWidth())
                    laptops.forEach { host ->
                        HostCard(host, connecting = host.address == connecting) { vm.bt.connect(host) }
                    }
                    OutlinedButton(onClick = { showGuide = !showGuide }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (showGuide) "Hide steps" else "Add another laptop")
                    }
                }
                AnimatedVisibility(laptops.isEmpty() || showGuide, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    PairGuide(vm.bt)
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Card(
            onClick = vm::openWifi,
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(painterResource(R.drawable.ic_laptop), null, tint = colors.primary)
                Column(Modifier.weight(1f)) {
                    Text("Want slide pictures and notes?", style = MaterialTheme.typography.titleSmall)
                    Text("Use PPTier for Windows", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                Icon(painterResource(R.drawable.ic_next), null, tint = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String, action: String, onAction: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = colors.secondaryContainer, contentColor = colors.onSecondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(body, style = MaterialTheme.typography.bodyLarge)
            Button(onClick = onAction, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(action, style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
private fun HostCard(host: BluetoothKeyboard.Host, connecting: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    ElevatedCard(onClick = onClick, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            MorphingBadge(signal = 0, size = 48.dp, color = colors.secondaryContainer) {
                Icon(painterResource(R.drawable.ic_laptop), null, tint = colors.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(host.name, style = MaterialTheme.typography.titleLarge)
                Text(if (connecting) "Connecting…" else "Tap to connect", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            if (connecting) LoadingIndicator(Modifier.size(36.dp))
        }
    }
}

@Composable
private fun PairGuide(bt: BluetoothKeyboard) {
    val colors = MaterialTheme.colorScheme
    val visible = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { bt.refreshHosts() }
    val name = bt.phoneName
    Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text("Connect a laptop (one time)", style = MaterialTheme.typography.titleLarge)
            Step(1, "On the laptop, open Bluetooth settings", "Windows: Settings → Bluetooth & devices → Add device → Bluetooth\nMac: System Settings → Bluetooth")
            Step(2, "Make this phone visible", "It shows up on the laptop as “$name”.") {
                FilledTonalButton(onClick = {
                    visible.launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180))
                }) { Text("Make visible") }
            }
            Step(3, "Click “$name” on the laptop", "Accept the code on both screens. It's the same number.")
            Step(4, "Done", "PPTier connects by itself, and next time it reconnects automatically.")
        }
    }
}

@Composable
private fun Step(n: Int, title: String, body: String, extra: @Composable () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        MorphingBadge(signal = n, size = 40.dp, color = colors.primary) {
            Text("$n", color = colors.onPrimary, style = MaterialTheme.typography.titleMedium)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            extra()
        }
    }
}

// ---------------------------------------------------------------- connected: the clicker

@Composable
private fun BtRemote(vm: RemoteViewModel, host: BluetoothKeyboard.Host, contentPadding: PaddingValues) {
    val colors = MaterialTheme.colorScheme
    val ui by vm.ui.collectAsStateWithLifecycle()
    val hostView = LocalView.current
    var nextSignal by remember { mutableIntStateOf(0) }
    var backSignal by remember { mutableIntStateOf(0) }
    var startedAt by remember { mutableStateOf<Long?>(null) }
    var menu by remember { mutableStateOf(false) }
    var gotoOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.presses.collect { cmd ->
            if (cmd == "next") { nextSignal++; if (startedAt == null) startedAt = System.currentTimeMillis() } else backSignal++
            hostView.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().padding(contentPadding).padding(horizontal = 16.dp, vertical = 8.dp)) {
        val wide = maxWidth > maxHeight && maxWidth >= 600.dp

        val top: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatusDot(true)
                Column(Modifier.weight(1f)) {
                    Text(host.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text("Connected by Bluetooth", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
                TalkTimer(startedAt, 0)
                Box {
                    IconButton(onClick = { menu = true }) { Icon(painterResource(R.drawable.ic_more), contentDescription = "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(20.dp)) {
                        DropdownMenuItem(text = { Text("Restart the timer") }, onClick = { menu = false; startedAt = System.currentTimeMillis() })
                        DropdownMenuItem(
                            text = { Text("Volume buttons = Next/Back") },
                            trailingIcon = { Switch(checked = ui.volumeKeys, onCheckedChange = null) },
                            onClick = { vm.setVolumeKeys(!ui.volumeKeys) },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("Disconnect") }, onClick = { menu = false; vm.bt.disconnect() })
                        DropdownMenuItem(text = { Text("PPTier for Windows (Wi-Fi)") }, onClick = { menu = false; vm.bt.disconnect(); vm.openWifi() })
                    }
                }
            }
        }

        val actions: @Composable () -> Unit = {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { vm.send("start") }) {
                    Icon(painterResource(R.drawable.ic_play), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Start")
                }
                FilledTonalButton(onClick = { vm.send("startHere") }) { Text("From this slide") }
                FilledTonalButton(onClick = { vm.send("blank") }) {
                    Icon(painterResource(R.drawable.ic_blank), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Blank")
                }
                FilledTonalButton(onClick = { gotoOpen = true }) { Text("Go to slide…") }
                FilledTonalButton(onClick = { vm.send("stop") }) { Text("End") }
            }
        }

        val buttons: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PressButton("NEXT", R.drawable.ic_next, primary = true, signal = nextSignal, onPress = { vm.send("next") }, Modifier.weight(2.2f).fillMaxWidth())
                PressButton("BACK", R.drawable.ic_back, primary = false, signal = backSignal, onPress = { vm.send("back") }, Modifier.weight(1f).fillMaxWidth())
            }
        }

        val tip = if (ui.volumeKeys) "Tip: volume down = next · volume up = back" else "Tip: turn on volume buttons in the ⋮ menu"

        if (wide) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                buttons(Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    top()
                    actions()
                    Spacer(Modifier.weight(1f))
                    Text(tip, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                top()
                actions()
                buttons(Modifier.weight(1f).fillMaxWidth())
                Text(tip, style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp), color = colors.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }

    if (gotoOpen) GoToDialog(onDismiss = { gotoOpen = false }) { n -> gotoOpen = false; vm.send("goto", mapOf("slide" to n - 1)) }
}

@Composable
private fun GoToDialog(onDismiss: () -> Unit, onGo: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val n = text.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Go to slide") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { v -> text = v.filter { it.isDigit() }.take(4) },
                singleLine = true,
                placeholder = { Text("Slide number") },
                textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center),
                shape = RoundedCornerShape(20.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (n != null && n > 0) onGo(n) }),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { Button(onClick = { n?.let(onGo) }, enabled = n != null && n > 0) { Text("Go") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
