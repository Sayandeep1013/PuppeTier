@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.pptier.remote.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pptier.remote.LinkState
import com.pptier.remote.R
import com.pptier.remote.RemoteViewModel
import com.pptier.remote.UiState
import com.pptier.remote.net.Laptop
import com.pptier.remote.net.LocalNetwork
import com.pptier.remote.net.Way
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The second way to connect: any network the phone and laptop share. Lists the laptops found that way, says how to
 * get both on one network, and how to connect by address when they still can't see each other.
 */
@Composable
fun ConnectScreen(ui: UiState, vm: RemoteViewModel, contentPadding: PaddingValues) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val friendly = vm.bt.friendly
    val searching by vm.lan.searching.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(LocalNetwork.allowed(context)) }
    val permission = rememberPermissionAsker({ LocalNetwork.permissions() }) {
        allowed = LocalNetwork.allowed(context)
        vm.startFinding()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = LocalNetwork.allowed(context)
        vm.startFinding()
    }
    LaunchedEffect(Unit) { if (vm.askLocalNetworkOnce()) permission.askQuietly() }
    // Null until looked up, so the "no network" card doesn't flash by.
    val addresses by produceState<List<String>?>(null) {
        while (true) {
            value = withContext(Dispatchers.IO) { vm.lan.addresses() }
            delay(2000)
        }
    }
    val found = ui.nearby.filter { it.lan != null }
    val vpn by produceState(false) {
        while (true) {
            value = withContext(Dispatchers.IO) { vm.lan.vpnOn() }
            delay(2000)
        }
    }

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        TopAppBar(
            title = { BarTitle("Wi-Fi, hotspot or USB cable") },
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
            HeroShape(size = 144.dp, color = friendly.color, searching = searching && ui.link == LinkState.Idle) {
                Icon(painterResource(R.drawable.ic_wifi), null, modifier = Modifier.size(40.dp))
            }
            Text(
                "Put this phone, ${friendly.text}, and the laptop on one network. It doesn't need internet, only PuppeTier open on the laptop.",
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            AnimatedContent(
                targetState = ui.link,
                contentKey = { it::class },
                transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith fadeOut() },
                label = "link",
            ) { state -> LinkCard(state, friendly.text, onCancel = vm::cancelLink) }

            if (!allowed) {
                NetworkPermissionCard(permission)
            } else if (addresses?.isEmpty() == true) {
                InfoCard(
                    "This phone isn't on a network yet",
                    "Join the laptop's Wi-Fi, or use a hotspot or a USB cable as shown below.",
                    action = "Open Wi-Fi settings", onAction = { context.openWifiSettings() },
                    icon = R.drawable.ic_wifi,
                )
            } else if (vpn && found.isEmpty()) {
                InfoCard(
                    "No laptop yet",
                    "A VPN is on, and it can hide the laptop. Turn it off for now, or use Bluetooth.",
                    action = "VPN settings", onAction = { context.openVpnSettings() },
                    icon = R.drawable.ic_wifi,
                    secondaryAction = "Use Bluetooth", onSecondary = vm::openHome,
                )
            }

            SectionHeader("Laptops on this network", Modifier.padding(top = 4.dp))
            Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(Space.Gap)) {
                found.forEach { laptop -> LaptopCard(laptop.copy(ble = null), ui.link) { vm.connectTo(laptop, only = Way.Wifi) } }
                if (found.isEmpty()) {
                    if (searching) SearchingRow("Looking for laptops with PuppeTier…")
                    else Text("Not looking yet.", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                    Text(
                        "This needs the newest PuppeTier on the laptop. If it has no “Wi-Fi, hotspot or USB cable” section, update it there first.",
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                    )
                }
            }

            SectionHeader("Get on the same network", Modifier.padding(top = 4.dp))
            NetworkWay(R.drawable.ic_wifi, "The same Wi-Fi", "Guest and office Wi-Fi often keeps devices apart. If the laptop doesn't show up, use a hotspot or cable. A VPN on the phone or the laptop can hide them from each other too.")
            NetworkWay(
                R.drawable.ic_hotspot, "This phone's hotspot", "Turn it on, then join it on the laptop like any Wi-Fi. Laptop can't see it? Set the hotspot to 2.4 GHz.",
                action = "Hotspot settings", onAction = { context.openHotspotSettings() },
            )
            NetworkWay(
                R.drawable.ic_laptop, "The laptop's hotspot",
                "Windows: Settings → Network & internet → Mobile hotspot. Turn it on, then join it on this phone. Windows only offers it while the laptop itself is online.",
                action = "Wi-Fi settings", onAction = { context.openWifiSettings() },
            )
            NetworkWay(
                R.drawable.ic_usb, "A USB cable",
                "Plug the phone into the laptop, then turn on USB tethering. The laptop may then use this phone's mobile data for its own internet, so turn it off after your talk.",
                action = "Tethering settings", onAction = { context.openHotspotSettings() },
            )

            SectionHeader("Still not there?", Modifier.padding(top = 4.dp))
            AddressCard(addresses.orEmpty())

            OlderHelper(ui, vm)
        }
    }

    ui.askPinFor?.let { laptop -> PinDialog(laptop, ui.pinError, vm::submitPin, vm::dismissPin) }
}

/** One way to get the phone and the laptop on the same network. */
@Composable
private fun NetworkWay(icon: Int, title: String, body: String, action: String? = null, onAction: () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ShapeBadge(MaterialShapes.Cookie6Sided, colors.secondaryContainer, 44.dp) {
                Icon(painterResource(icon), null, Modifier.size(22.dp), tint = colors.onSecondaryContainer)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                if (action != null) {
                    FilledTonalButton(onClick = onAction, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 4.dp)) { Text(action) }
                }
            }
        }
    }
}

/** The other way round: the laptop calls this phone by its address. */
@Composable
private fun AddressCard(addresses: List<String>) {
    val colors = MaterialTheme.colorScheme
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(Space.Card), verticalArrangement = Arrangement.spacedBy(Space.Gap)) {
            Text("Connect from the laptop", style = MaterialTheme.typography.titleMedium)
            Text(
                "In PuppeTier on the laptop, click “Phone not showing up? Connect by address” and type this phone's address. Keep this screen open.",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
            )
            Text(
                "Wi-Fi that keeps devices apart (guest, hotel, office) blocks this as well. There, use a hotspot or a cable.",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
            )
            if (addresses.isEmpty()) {
                Text("This phone has no address yet: it isn't on a network.", style = MaterialTheme.typography.bodyLarge)
            } else {
                SelectionContainer {
                    Column {
                        addresses.forEach {
                            // On one line, however large the text: an address broken in two is easy to copy wrong.
                            Text(
                                it, style = MaterialTheme.typography.headlineSmall, color = colors.primary, maxLines = 1,
                                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.headlineSmall.fontSize),
                            )
                        }
                    }
                }
                if (addresses.size > 1) {
                    Text("More than one? Try them one by one.", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

/** For people who still run the older helper (node server.js) instead of PuppeTier for Windows. Closed unless wanted. */
@Composable
private fun OlderHelper(ui: UiState, vm: RemoteViewModel) {
    val colors = MaterialTheme.colorScheme
    var address by rememberSaveable { mutableStateOf("") }
    TextButton(onClick = vm::toggleHelper, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp)) {
        Text(if (ui.helperOpen) "Hide the older Wi-Fi helper" else "Older Wi-Fi helper (advanced)")
    }
    AnimatedVisibility(ui.helperOpen, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.Gap)) {
            Text(
                "For laptops running the older helper (node server.js), on the same Wi-Fi or this phone's hotspot.",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
            )
            ui.laptops.forEach { laptop ->
                WifiLaptopCard(
                    laptop = laptop,
                    connecting = ui.connecting?.host == laptop.host,
                    enabled = ui.connecting == null,
                    onClick = { vm.pick(laptop) },
                )
            }
            if (ui.laptops.isEmpty()) SearchingRow("Looking for the helper…")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Address in the laptop window") },
                    placeholder = { Text("192.168.0.100") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (address.isNotBlank()) vm.connectManual(address) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                FilledTonalButton(
                    onClick = { vm.connectManual(address) },
                    enabled = address.isNotBlank() && ui.connecting == null,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) { Text("Connect") }
            }
        }
    }
}

/** Someone typed this phone's address on a laptop. Nothing goes on before a yes here. */
@Composable
internal fun AskingDialog(vm: RemoteViewModel) {
    val asking by vm.lan.asking.collectAsStateWithLifecycle()
    val laptop = asking ?: return
    AlertDialog(
        onDismissRequest = vm.lan::dismissAsking,
        icon = { Icon(painterResource(R.drawable.ic_laptop), null) },
        title = { Text("${laptop.name} wants to connect", textAlign = TextAlign.Center) },
        text = { Text("Only connect if this is the laptop you're presenting on${laptop.pc?.let { " ($it)" }.orEmpty()}.", Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { Button(onClick = vm::acceptAsking, shapes = ButtonDefaults.shapes()) { Text("Connect") } },
        dismissButton = { TextButton(onClick = vm.lan::dismissAsking, shapes = ButtonDefaults.shapes()) { Text("Not now") } },
    )
}

@Composable
private fun WifiLaptopCard(laptop: Laptop, connecting: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh, disabledContainerColor = colors.surfaceContainerHigh),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ShapeBadge(MaterialShapes.Cookie9Sided, colors.secondaryContainer, 52.dp) {
                Icon(painterResource(R.drawable.ic_laptop), null, Modifier.size(24.dp), tint = colors.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(laptop.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (connecting) "Connecting…" else laptop.host, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            if (connecting) LoadingIndicator(Modifier.size(36.dp))
        }
    }
}

@Composable
private fun PinDialog(laptop: Laptop, error: String?, onPin: (String) -> Unit, onDismiss: () -> Unit) {
    var pin by remember(laptop.host) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_laptop), null) },
        title = { Text("Connect to ${laptop.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.Gap)) {
                Text("Type the PIN shown in the laptop helper's window.")
                OutlinedTextField(
                    value = pin,
                    onValueChange = { v -> pin = v.filter { it.isDigit() }.take(8) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center),
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (pin.isNotEmpty()) onPin(pin) }),
                    isError = error != null,
                    supportingText = { error?.let { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { Button(onClick = { onPin(pin) }, enabled = pin.isNotEmpty(), shapes = ButtonDefaults.shapes()) { Text("Connect") } },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}
