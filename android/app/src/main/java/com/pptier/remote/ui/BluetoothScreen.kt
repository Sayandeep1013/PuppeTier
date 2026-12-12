@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.pptier.remote.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pptier.remote.R
import com.pptier.remote.RemoteViewModel
import com.pptier.remote.bt.BluetoothKeyboard
import com.pptier.remote.bt.BluetoothKeyboard.Status
import kotlinx.coroutines.delay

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
    val permission = rememberPermissionAsker({ vm.bt.permissions() }) { vm.bt.start() }
    val enable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.bt.start() }
    var adding by remember { mutableStateOf(false) }
    val friendly = vm.bt.friendly
    var locationOff by remember { mutableStateOf(vm.finder.needsLocationOn) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1500)
            locationOff = vm.finder.needsLocationOn
        }
    }

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        TopAppBar(
            title = { BarTitle("Bluetooth keyboard") },
            navigationIcon = {
                IconButton(onClick = vm::openHome, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_back), contentDescription = "Back to laptops nearby")
                }
            },
            windowInsets = WindowInsets(0),
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.Edge)
                .padding(bottom = Space.Section),
            verticalArrangement = Arrangement.spacedBy(Space.Gap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HeroShape(size = 144.dp, color = friendly.color) {
                Icon(painterResource(R.drawable.ic_bluetooth), null, modifier = Modifier.size(40.dp))
            }
            Text(
                "A wireless clicker for any computer with Bluetooth. No Wi-Fi, nothing to install there.",
                style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            Text(
                "Keep PuppeTier on screen while you present: the keyboard disconnects when you leave the app.\n$START_THERE",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
            )

            when (status) {
                Status.Unsupported -> InfoCard(
                    "This phone can't act as a Bluetooth keyboard",
                    "The other way is to install PuppeTier for Windows on the laptop. It also shows slide pictures and notes.",
                    action = "Use PuppeTier for Windows", onAction = vm::openHome, icon = R.drawable.ic_laptop,
                )
                Status.NeedsPermission -> InfoCard(
                    "Allow nearby devices",
                    when {
                        permission.blocked -> "Android doesn't ask again after a no. Open the settings, tap Permissions and allow Nearby devices (Location on Android 11 and older)."
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ->
                            "PuppeTier uses Bluetooth to find your laptop and work as its clicker. On this Android version that permission is called Location. PuppeTier never looks up where you are."
                        else -> "PuppeTier uses Bluetooth to find your laptop and work as its clicker."
                    },
                    action = if (permission.blocked) "Open settings" else "Allow", onAction = permission::ask, icon = R.drawable.ic_bluetooth,
                )
                Status.BluetoothOff -> InfoCard(
                    "Bluetooth is off",
                    "Turn it on to connect to your laptop.",
                    action = "Turn on Bluetooth", onAction = { runCatching { enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) } }, icon = R.drawable.ic_bluetooth,
                )
                Status.Starting -> BusyCard("Getting Bluetooth ready…", "This takes a second.")
                is Status.Failed -> InfoCard("That didn't work", status.message, action = "Try again", onAction = vm.bt::dismissError)
                is Status.Ready, is Status.Pairing, is Status.Connecting, is Status.Connected -> {
                    val connecting = status as? Status.Connecting
                    val showNew = hosts.isEmpty() || adding || status is Status.Pairing
                    if (!showNew) {
                        if (connecting != null) BusyCard("Connecting to ${connecting.host.name}…", "Make sure its Bluetooth is on.")
                        SectionHeader("Your laptops")
                        hosts.forEach { host ->
                            HostCard(host, busy = host.address == connecting?.host?.address, enabled = true, subtitle = "Tap to connect") { vm.bt.connect(host) }
                        }
                        OutlinedButton(
                            onClick = { adding = true },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        ) { Text("Connect a new laptop") }
                    } else {
                        ConnectNew(vm.bt, status, locationOff, onCancel = if (hosts.isNotEmpty()) ({ adding = false }) else null)
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            OtherWayCard(
                icon = R.drawable.ic_laptop,
                title = "Want slide pictures and notes?",
                body = "Use PuppeTier for Windows on the laptop",
                onClick = vm::openHome,
            )
        }
    }
}

/** First-time connection: the phone finds the laptop (main path) or the laptop finds the phone (fallback). */
@Composable
private fun ConnectNew(bt: BluetoothKeyboard, status: Status, locationOff: Boolean, onCancel: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val nearby by bt.nearby.collectAsStateWithLifecycle()
    val scanning by bt.scanning.collectAsStateWithLifecycle()
    val visibleName by bt.visibleName.collectAsStateWithLifecycle()
    var fromLaptop by remember { mutableStateOf(false) }
    val pairing = status as? Status.Pairing
    val connecting = status as? Status.Connecting

    // While this screen is open: look for laptops, and show up on them as "PuppeTier · Red Tomato".
    DisposableEffect(Unit) {
        bt.beginPairing()
        bt.startScan()
        onDispose { bt.stopScan(); bt.endPairing() }
    }
    // Location was just switched on: a search can work now.
    LaunchedEffect(locationOff) { if (!locationOff) bt.startScan() }

    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Space.Card), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Connect a laptop", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (onCancel != null) TextButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            }
            AnimatedContent(targetState = fromLaptop, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "flow") { manual ->
                if (!manual) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        NumberedStep(1, "On the laptop, open Bluetooth settings", "Windows: Settings → Bluetooth & devices\nMac: System Settings → Bluetooth", colors.primary)
                        NumberedStep(2, "Tap your laptop here", "Only laptops and computers show up.", colors.primary)
                        when {
                            pairing != null -> BusyCard(
                                "Check ${pairing.host.name}",
                                "Click Yes / Pair on the laptop and check the code matches. Accept it here too.",
                            )
                            connecting != null -> BusyCard("Connecting to ${connecting.host.name}…", "Almost there.")
                            else -> Column(verticalArrangement = Arrangement.spacedBy(Space.Gap)) {
                                nearby.forEach { host ->
                                    HostCard(host, busy = false, enabled = true, subtitle = if (host.bonded) "Paired before · tap to connect" else "Tap to pair") { bt.pair(host) }
                                }
                                if (locationOff) {
                                    LocationCard()
                                } else if (scanning) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.Gap)) {
                                        LoadingIndicator(Modifier.size(36.dp))
                                        Text(
                                            if (nearby.isEmpty()) "Looking for laptops nearby…" else "Still looking…",
                                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                                        )
                                    }
                                } else {
                                    FilledTonalButton(onClick = bt::startScan, shapes = ButtonDefaults.shapes()) { Text("Look again") }
                                }
                            }
                        }
                        TextButton(onClick = { fromLaptop = true }, shapes = ButtonDefaults.shapes()) { Text("Can't see your laptop? Pair from the laptop instead") }
                    }
                } else {
                    FromLaptop(bt, visibleName) { fromLaptop = false }
                }
            }
        }
    }
}

@Composable
private fun FromLaptop(bt: BluetoothKeyboard, visibleName: String, onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val visible = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { bt.refreshHosts() }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        NumberedStep(1, "On the laptop, add a device", "Windows: Settings → Bluetooth & devices → Add device → Bluetooth\nMac: System Settings → Bluetooth", colors.primary)
        NumberedStep(2, "Make this phone visible", "", colors.primary) {
            FilledTonalButton(onClick = {
                bt.beginPairing()
                visible.launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180))
            }, shapes = ButtonDefaults.shapes()) { Text("Make visible") }
        }
        NumberedStep(3, "Click “$visibleName” on the laptop", "Accept the code on both screens. It's the same number.", colors.primary)
        NumberedStep(4, "Done", "PuppeTier connects by itself, and reconnects automatically next time.", colors.primary)
        TextButton(onClick = onBack, shapes = ButtonDefaults.shapes()) { Text("Back to finding the laptop from this phone") }
    }
}

@Composable
private fun HostCard(host: BluetoothKeyboard.Host, busy: Boolean, enabled: Boolean, subtitle: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        enabled = enabled && !busy,
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh, disabledContainerColor = colors.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ShapeBadge(MaterialShapes.Cookie9Sided, colors.secondaryContainer, 48.dp) {
                Icon(painterResource(R.drawable.ic_laptop), null, Modifier.size(24.dp), tint = colors.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(host.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (busy) "Connecting…" else subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            if (busy) LoadingIndicator(Modifier.size(36.dp))
        }
    }
}

// ---------------------------------------------------------------- connected: the clicker

/** F5 only starts a show in PowerPoint and Impress on Windows and Linux. */
private const val START_THERE = "On a Mac, a Chromebook or in a browser, start the show on the computer. Then Next and Back work from here."

@Composable
private fun BtRemote(vm: RemoteViewModel, host: BluetoothKeyboard.Host, contentPadding: PaddingValues) {
    val colors = MaterialTheme.colorScheme
    val ui by vm.ui.collectAsStateWithLifecycle()
    val hostView = LocalView.current
    var nextSignal by remember { mutableIntStateOf(0) }
    var backSignal by remember { mutableIntStateOf(0) }
    val startedAt by vm.keyboardTalkStart.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var gotoOpen by remember { mutableStateOf(false) }
    var confirmDisconnect by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var confirmEnd by remember { mutableStateOf(false) }
    // Back would drop the connection in the middle of a talk: ask, like Disconnect does.
    BackHandler { confirmDisconnect = true }

    LaunchedEffect(Unit) {
        vm.presses.collect { cmd ->
            if (cmd == "next") nextSignal++ else backSignal++
            hostView.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().padding(contentPadding).padding(horizontal = Space.Edge, vertical = 8.dp)) {
        val wide = maxWidth > maxHeight && maxWidth >= 560.dp

        val veryShort = isVeryShort(maxHeight)
        val tight = isTight(if (wide) (maxWidth - Space.Edge) * 0.575f else maxWidth)
        // With large text not everything fits above NEXT and BACK: this much of the screen scrolls, they keep their place.
        val upper = maxHeight * (if (veryShort) 0.6f else 0.46f)

        val top: @Composable () -> Unit = {
            if (tight) TalkTimer(startedAt, 0)
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusDot(true)
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(host.name, style = MaterialTheme.typography.titleMedium, maxLines = if (tight) 2 else 1, overflow = TextOverflow.Ellipsis)
                    Text("Connected as a Bluetooth keyboard", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, maxLines = if (tight) 4 else 1, overflow = TextOverflow.Ellipsis)
                }
                if (!tight) TalkTimer(startedAt, 0)
                Box {
                    IconButton(onClick = { menu = true }, shapes = IconButtonDefaults.shapes()) {
                        Icon(painterResource(R.drawable.ic_more), contentDescription = "More options")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = MaterialTheme.shapes.large) {
                        MenuItem("Restart the timer", R.drawable.ic_replay, enabled = startedAt != null, onClick = { menu = false; vm.keyboardTalkStart.value = System.currentTimeMillis() })
                        MenuItem(
                            "Volume buttons = Next/Back", R.drawable.ic_volume,
                            trailing = { Switch(checked = ui.volumeKeys, onCheckedChange = null) },
                            onClick = { vm.setVolumeKeys(!ui.volumeKeys) },
                        )
                        HorizontalDivider()
                        MenuItem("Disconnect", R.drawable.ic_close, onClick = { menu = false; confirmDisconnect = true })
                        MenuItem("Use PuppeTier for Windows", R.drawable.ic_laptop, onClick = { menu = false; confirmLeave = true })
                    }
                }
            }
        }

        // Every key a presentation app understands, as labelled buttons that wrap instead of hiding off-screen.
        val actions: @Composable () -> Unit = {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Start", R.drawable.ic_play) { vm.send("start") }
                ActionButton("From this slide", R.drawable.ic_play_here) { vm.send("startHere") }
                ActionButton("Blank", R.drawable.ic_blank) { vm.send("blank") }
                ActionButton("Go to slide", R.drawable.ic_hash) { gotoOpen = true }
                ActionButton("End", R.drawable.ic_stop) { confirmEnd = true }
            }
        }

        val buttons: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PressButton("NEXT", "Next slide", R.drawable.ic_next, primary = true, signal = nextSignal, onPress = { vm.send("next") }, Modifier.weight(2f).fillMaxWidth())
                PressButton("BACK", "Previous slide", R.drawable.ic_back, primary = false, signal = backSignal, onPress = { vm.send("back") }, Modifier.weight(1f).fillMaxWidth())
            }
        }

        val tips: @Composable () -> Unit = {
            Text(
                if (ui.volumeKeys) "Volume down = next · volume up = back" else "Turn on volume buttons in the ⋮ menu",
                style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant,
            )
            Text("$START_THERE Keep PuppeTier on screen.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }

        if (wide) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Space.Edge)) {
                buttons(Modifier.weight(0.85f).fillMaxHeight())
                Column(Modifier.weight(1.15f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.Gap)) {
                    top()
                    actions()
                    tips()
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Space.Gap)) {
                if (!veryShort) top()
                val scroll = rememberScrollState()
                Column(
                    Modifier.fillMaxWidth().heightIn(max = upper).fadingEdges(scroll).verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(Space.Gap),
                ) {
                    if (veryShort) top()
                    actions()
                    tips()
                }
                buttons(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }

    if (gotoOpen) GoToDialog(onDismiss = { gotoOpen = false }) { n -> gotoOpen = false; vm.send("goto", mapOf("slide" to n - 1)) }
    if (confirmDisconnect) ConfirmDialog(
        "Disconnect from ${host.name}?", "The phone stops working as its clicker until you connect again.", "Disconnect", R.drawable.ic_close,
        onConfirm = vm.bt::disconnect, onDismiss = { confirmDisconnect = false },
    )
    if (confirmLeave) ConfirmDialog(
        "Stop being a keyboard?", "The phone disconnects from ${host.name} and looks for laptops with PuppeTier.", "Switch", R.drawable.ic_laptop,
        onConfirm = { vm.bt.disconnect(); vm.openHome() }, onDismiss = { confirmLeave = false },
    )
    if (confirmEnd) ConfirmDialog(
        "End the slideshow?", "This presses Esc on ${host.name}.", "End slideshow", R.drawable.ic_stop,
        onConfirm = { vm.send("stop") }, onDismiss = { confirmEnd = false },
    )
}

@Composable
private fun ActionButton(text: String, icon: Int, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(icon), null, Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(text)
    }
}

@Composable
private fun GoToDialog(onDismiss: () -> Unit, onGo: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val n = text.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_hash), null) },
        title = { Text("Go to slide") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { v -> text = v.filter { it.isDigit() }.take(4) },
                singleLine = true,
                placeholder = { Text("Slide number") },
                textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center),
                shape = MaterialTheme.shapes.large,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (n != null && n > 0) onGo(n) }),
                supportingText = { Text("Types the number and presses Enter on the laptop.") },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { Button(onClick = { n?.let(onGo) }, enabled = n != null && n > 0, shapes = ButtonDefaults.shapes()) { Text("Go") } },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}
