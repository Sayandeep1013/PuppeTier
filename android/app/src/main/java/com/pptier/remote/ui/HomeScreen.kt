@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.pptier.remote.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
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
import com.pptier.remote.net.LocalNetwork
import com.pptier.remote.net.NearbyLaptop
import com.pptier.remote.net.Way
import kotlinx.coroutines.delay

/** "#3BA7F5" → Color, or null. */
internal fun hexColor(hex: String?): Color? =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()

/**
 * The first screen: this phone's name, the laptops nearby that run PuppeTier for Windows (over Bluetooth or a shared
 * network), and the other ways to connect. Tap a laptop to connect. No pairing.
 */
@Composable
fun HomeScreen(vm: RemoteViewModel, contentPadding: PaddingValues) {
    val colors = MaterialTheme.colorScheme
    val ui by vm.ui.collectAsStateWithLifecycle()
    val searchingBluetooth by vm.finder.searching.collectAsStateWithLifecycle()
    val searchingWifi by vm.lan.searching.collectAsStateWithLifecycle()
    val update by vm.updater.state.collectAsStateWithLifecycle()
    val friendly = vm.bt.friendly
    var about by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val hasBluetooth = vm.finder.hasBluetooth
    var allowed by remember { mutableStateOf(vm.bt.hasPermission()) }
    var networkAllowed by remember { mutableStateOf(LocalNetwork.allowed(context)) }
    var bluetoothOn by remember { mutableStateOf(vm.finder.bluetoothOn) }
    var locationOff by remember { mutableStateOf(vm.finder.needsLocationOn) }
    fun look() {
        allowed = vm.bt.hasPermission()
        networkAllowed = LocalNetwork.allowed(context)
        bluetoothOn = vm.finder.bluetoothOn
        locationOff = vm.finder.needsLocationOn
    }
    val permission = rememberPermissionAsker({ (if (hasBluetooth) vm.bt.permissions() else emptyArray<String>()) + LocalNetwork.permissions() }) {
        look()
        vm.startFinding()
    }
    val enable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        look()
        vm.startFinding()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        look()
        vm.startFinding()
    }
    LaunchedEffect(allowed) { if (vm.askLocalNetworkOnce()) permission.askQuietly() }
    // Notice Bluetooth (or Location, on older phones) being switched on or off from the quick settings.
    LaunchedEffect(Unit) {
        var round = 0
        while (true) {
            delay(1500)
            val was = bluetoothOn
            val couldNotSee = locationOff
            look()
            if (couldNotSee && !locationOff) vm.finder.stop() // a search begun without Location stays blind: begin again
            // Also look again now and then, in case Android stopped the search.
            if (was != bluetoothOn || couldNotSee != locationOff || ++round % 6 == 0) vm.checkBluetoothSearch()
        }
    }

    val link = ui.link
    val heroShape = when (link) {
        is LinkState.Connecting, is LinkState.WaitingForAllow -> MaterialShapes.Clover8Leaf
        is LinkState.Blocked, is LinkState.Failed -> MaterialShapes.Cookie6Sided
        LinkState.Idle -> if (ui.nearby.isNotEmpty()) MaterialShapes.Cookie12Sided else MaterialShapes.Cookie9Sided
    }

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        TopAppBar(
            title = { Text("PuppeTier", style = MaterialTheme.typography.titleLarge) },
            actions = { HomeMenu(vm, onAbout = { about = true }) },
            windowInsets = WindowInsets(0),
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        // Who this phone is, and what it can connect to. Side by side when the phone is held sideways.
        val identity: @Composable ColumnScope.() -> Unit = {
            // Identity: who this phone is, so the person at the laptop knows which one to allow.
            HeroShape(
                size = 188.dp,
                color = friendly.color,
                searching = (searchingBluetooth || searchingWifi) && link == LinkState.Idle,
                shape = heroShape,
            ) {
                Icon(painterResource(R.drawable.ic_phone), contentDescription = null, modifier = Modifier.size(44.dp))
            }
            Column(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("THIS PHONE IS", style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.6.sp), color = colors.onSurfaceVariant)
                Text(
                    friendly.text,
                    style = MaterialTheme.typography.displaySmall,
                    color = friendly.color.asText(),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = MaterialTheme.typography.displaySmall.fontSize),
                )
            }

        }
        val actions: @Composable ColumnScope.() -> Unit = {
            AnimatedVisibility(update.worthShowing(), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Box(Modifier.padding(top = 4.dp)) { UpdateCard(update, vm.updater, live = false) }
            }

            AnimatedContent(
                targetState = link,
                contentKey = { it::class },
                transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith fadeOut() },
                label = "link",
            ) { state -> LinkCard(state, friendly.text, onCancel = vm::cancelLink) }

            // What keeps Bluetooth from working, if anything. Nothing to say on a device that has none.
            when {
                !hasBluetooth -> if (!networkAllowed) NetworkPermissionCard(permission)
                !allowed -> InfoCard(
                    "Allow nearby devices",
                    when {
                        permission.blocked -> "Android doesn't ask again after a no. Open the settings, tap Permissions and allow Nearby devices (Location on Android 11 and older)."
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ->
                            "PuppeTier uses Bluetooth to find your laptop. On this Android version that permission is called Location. PuppeTier never looks up where you are."
                        else -> "PuppeTier uses Bluetooth to find your laptop. It never uses your location."
                    },
                    action = if (permission.blocked) "Open settings" else "Allow", onAction = permission::ask,
                    icon = R.drawable.ic_bluetooth,
                )
                !bluetoothOn -> InfoCard(
                    "Bluetooth is off",
                    "Turn it on to find your laptop. No pairing needed.",
                    action = "Turn on Bluetooth", onAction = { runCatching { enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) } },
                    icon = R.drawable.ic_bluetooth,
                )
                locationOff -> LocationCard()
            }

            SectionHeader("Laptops nearby", Modifier.padding(top = 4.dp))
            Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(Space.Gap)) {
                ui.nearby.forEach { laptop -> LaptopCard(laptop, link) { vm.connectTo(laptop) } }
                if (ui.nearby.isEmpty()) {
                    if (searchingBluetooth || searchingWifi) SearchingRow("Looking for laptops with PuppeTier…")
                    HowToCard(friendly.color, onSend = { context.shareLaptopApp() })
                }
            }

            SectionHeader("Other ways to connect", Modifier.padding(top = 4.dp))
            OtherWayCard(
                icon = R.drawable.ic_wifi,
                title = "Wi-Fi, hotspot or USB cable",
                body = "No Bluetooth on the laptop, or it won't connect?",
                onClick = vm::openWifi,
            )
            OtherWayCard(
                icon = R.drawable.ic_keyboard,
                title = "Laptop without PuppeTier?",
                body = if (vm.bt.supported) "This phone becomes a Bluetooth keyboard: Next and Back on any computer with Bluetooth"
                else "A phone with Bluetooth and Android 9 or newer can be its keyboard. This one can't, so install PuppeTier on the laptop instead.",
                onClick = vm::openKeyboard,
            )
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth > maxHeight && maxWidth >= 560.dp) {
                Row(Modifier.fillMaxSize().padding(horizontal = Space.Edge), horizontalArrangement = Arrangement.spacedBy(Space.Section)) {
                    Column(
                        Modifier.weight(0.8f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = Space.Section),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Space.Gap, Alignment.CenterVertically),
                        content = identity,
                    )
                    Column(
                        Modifier.weight(1.2f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = Space.Section),
                        verticalArrangement = Arrangement.spacedBy(Space.Gap),
                        content = actions,
                    )
                }
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Space.Edge)
                        .padding(bottom = Space.Section),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Space.Gap),
                ) {
                    identity()
                    actions()
                }
            }
        }
    }

    if (about) AboutSheet(vm, live = false, onDismiss = { about = false })
}

@Composable
private fun HomeMenu(vm: RemoteViewModel, onAbout: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, shapes = IconButtonDefaults.shapes()) {
            Icon(painterResource(R.drawable.ic_more), contentDescription = "More options")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = MaterialTheme.shapes.large) {
            MenuItem("Use as a Bluetooth keyboard", R.drawable.ic_keyboard, onClick = { open = false; vm.openKeyboard() })
            MenuItem("Wi-Fi, hotspot or USB cable", R.drawable.ic_wifi, onClick = { open = false; vm.openWifi() })
            MenuItem("About and updates", R.drawable.ic_info, onClick = { open = false; onAbout() })
        }
    }
}

/** Where connecting stands. Shown on every screen that lists laptops. */
@Composable
internal fun LinkCard(state: LinkState, phoneName: String, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    when (state) {
        LinkState.Idle -> Spacer(Modifier.height(0.dp))
        is LinkState.Connecting -> BusyCard(
            "Connecting to ${state.laptop}…",
            when (state.way) {
                Way.Bluetooth -> "Over Bluetooth. Keep this phone near the laptop."
                Way.Wifi -> "Over Wi-Fi. Keep both on the same network."
            },
            onCancel = onCancel,
        )
        is LinkState.WaitingForAllow -> BusyCard(
            "Click Allow on ${state.laptop}",
            if (state.code != null) "Check that both screens show ${state.code}. The laptop is asking if $phoneName can control its slides over Wi-Fi. You only do this once."
            else "The laptop is asking if $phoneName can control its slides. You only do this once.",
            onCancel = onCancel,
            accent = hexColor(state.color) ?: colors.primary,
            code = state.code,
        )
        is LinkState.Blocked -> InfoCard(
            "${state.laptop} said no",
            "Someone clicked Block on the laptop. To try again, open PuppeTier on the laptop and click Unblock next to $phoneName.",
            action = "OK", onAction = onCancel,
        )
        is LinkState.Failed -> InfoCard("That didn't work", state.message, action = "OK", onAction = onCancel)
    }
}

@Composable
internal fun SearchingRow(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.Gap),
    ) {
        LoadingIndicator(Modifier.size(40.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Android 11 and older: with Location off a Bluetooth search finds nothing, or doesn't even start. */
@Composable
internal fun LocationCard() {
    val context = LocalContext.current
    InfoCard(
        "Turn on Location",
        "Android 11 and older only let apps find Bluetooth devices while Location is on. PuppeTier never looks up where you are.",
        action = "Open settings", onAction = { context.openLocationSettings() },
        icon = R.drawable.ic_bluetooth,
    )
}

/** Android 17 and newer: without this the phone can't hear laptops on its own network. */
@Composable
internal fun NetworkPermissionCard(permission: PermissionAsker) {
    InfoCard(
        "Allow nearby devices",
        if (permission.blocked) "Android doesn't ask again after a no. Open the settings, tap Permissions and allow Nearby devices."
        else "PuppeTier needs this to find your laptop on the same Wi-Fi, hotspot or cable.",
        action = if (permission.blocked) "Open settings" else "Allow", onAction = permission::ask,
        icon = R.drawable.ic_wifi,
    )
}

/** A laptop with PuppeTier, and the ways to reach it: "REIN · Bluetooth and Wi-Fi". */
@Composable
internal fun LaptopCard(laptop: NearbyLaptop, link: LinkState, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val accent = hexColor(laptop.color) ?: colors.primary
    val name = laptop.label
    val busy = (link as? LinkState.Connecting)?.laptop == name
    val enabled = link == LinkState.Idle || link is LinkState.Failed || link is LinkState.Blocked
    val ways = laptop.ways.joinToString(" and ") { it.label }
    Card(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = accent.copy(alpha = 0.16f).compositeOver(colors.surfaceContainerLow),
            disabledContainerColor = accent.copy(alpha = 0.10f).compositeOver(colors.surfaceContainerLow),
            disabledContentColor = colors.onSurface.copy(alpha = 0.6f),
        ),
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = "$name, over $ways. ${if (busy) "Connecting" else "Double-tap to connect"}"
            if (busy) stateDescription = "Connecting"
        },
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ShapeBadge(MaterialShapes.Cookie9Sided, accent, 56.dp) {
                Icon(painterResource(R.drawable.ic_laptop), null, Modifier.size(26.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleLarge,
                    color = if (laptop.name != null) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        busy -> "Connecting…"
                        laptop.pc != null -> "${laptop.pc} · $ways"
                        else -> ways
                    },
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
            }
            if (busy) LoadingIndicator(Modifier.size(40.dp), color = accent)
            // With large text the name needs the room more than the arrow does.
            else if (LocalDensity.current.fontScale < 1.5f) Box(Modifier.size(40.dp).background(accent.copy(alpha = 0.24f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_next), null, tint = colors.onSurface, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** A different way to use the phone, shown as a quiet tappable row. */
@Composable
internal fun OtherWayCard(icon: Int, title: String, body: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ShapeBadge(MaterialShapes.Cookie6Sided, colors.secondaryContainer, 44.dp) {
                Icon(painterResource(icon), null, Modifier.size(22.dp), tint = colors.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Icon(painterResource(R.drawable.ic_next), null, tint = colors.onSurfaceVariant)
        }
    }
}

/** First time here: three short steps, numbered in this phone's colour. */
@Composable
private fun HowToCard(accent: Color, onSend: () -> Unit) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Space.Card), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Don't see your laptop?", style = MaterialTheme.typography.titleMedium)
            NumberedStep(1, "Get PuppeTier for Windows on the laptop", "It's free at $PAGE. Open it, and it shows a name like “Orange Guava”.", accent) {
                FilledTonalButton(onClick = onSend, shapes = ButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_share), null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Send the link")
                }
            }
            NumberedStep(2, "Turn Bluetooth on, on both", "No pairing needed. Being on the same Wi-Fi works too.", accent)
            NumberedStep(3, "Tap the laptop's name here", "The first time, click Allow on the laptop.", accent)
        }
    }
}

@Composable
internal fun NumberedStep(number: Int, title: String, body: String, accent: Color, extra: @Composable () -> Unit = {}) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        ShapeBadge(MaterialShapes.Cookie9Sided, accent, 36.dp) {
            Text("$number", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Black))
        }
        Column(Modifier.weight(1f).widthIn(min = 0.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (body.isNotEmpty()) Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            extra()
        }
    }
}
