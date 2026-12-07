@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.pptier.remote.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pptier.remote.LinkState
import com.pptier.remote.R
import com.pptier.remote.RemoteViewModel
import com.pptier.remote.net.NearbyLaptop
import kotlinx.coroutines.delay

/** "#3BA7F5" → Color, or null. */
internal fun hexColor(hex: String?): Color? =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()

/**
 * The first screen: this phone's name, and the laptops nearby that run PuppeTier for Windows.
 * Tap one to connect. No pairing, no Wi-Fi.
 */
@Composable
fun HomeScreen(vm: RemoteViewModel, contentPadding: PaddingValues) {
    val colors = MaterialTheme.colorScheme
    val ui by vm.ui.collectAsStateWithLifecycle()
    val searching by vm.finder.searching.collectAsStateWithLifecycle()
    val friendly = vm.bt.friendly

    var allowed by remember { mutableStateOf(vm.bt.hasPermission()) }
    var bluetoothOn by remember { mutableStateOf(vm.finder.bluetoothOn) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = vm.bt.hasPermission()
        vm.startFinding()
    }
    val enable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        bluetoothOn = vm.finder.bluetoothOn
        vm.startFinding()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = vm.bt.hasPermission()
        bluetoothOn = vm.finder.bluetoothOn
        vm.startFinding()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.stopFinding() }
    // Notice Bluetooth being switched on or off from the quick settings.
    LaunchedEffect(Unit) {
        while (true) {
            delay(1500)
            val on = vm.finder.bluetoothOn
            if (on != bluetoothOn) { bluetoothOn = on; if (on) vm.startFinding() else vm.stopFinding() }
        }
    }

    val link = ui.link
    val heroShape = when (link) {
        is LinkState.Connecting, is LinkState.WaitingForAllow -> MaterialShapes.Clover8Leaf
        is LinkState.Blocked, is LinkState.Failed -> MaterialShapes.Cookie6Sided
        LinkState.Idle -> if (ui.nearby.isNotEmpty()) MaterialShapes.Cookie12Sided else MaterialShapes.Cookie9Sided
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { HomeMenu(vm) }
        HeroShape(
            size = 184.dp,
            color = friendly.color,
            searching = allowed && bluetoothOn && searching && link == LinkState.Idle,
            shape = heroShape,
        ) {
            Icon(painterResource(R.drawable.ic_phone), contentDescription = null, modifier = Modifier.size(46.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("THIS PHONE IS", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.6.sp), color = colors.onSurfaceVariant)
            Text(friendly.text, style = MaterialTheme.typography.displaySmall, color = friendly.color, textAlign = TextAlign.Center)
        }

        when {
            !allowed -> InfoCard(
                "Allow nearby devices",
                "PuppeTier uses Bluetooth to find your laptop. It never uses your location.",
                action = "Allow", onAction = { permission.launch(vm.bt.permissions()) },
            )
            !bluetoothOn -> InfoCard(
                "Bluetooth is off",
                "Turn it on to find your laptop.",
                action = "Turn on Bluetooth", onAction = { enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
            )
            else -> {
                AnimatedContent(
                    targetState = link,
                    contentKey = { it::class },
                    transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith fadeOut() },
                    label = "link",
                ) { state -> LinkCard(state, friendly.text, onCancel = vm::cancelLink) }

                Text(
                    "Laptops nearby",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
                Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val busyName = (link as? LinkState.Connecting)?.laptop
                    ui.nearby.forEach { laptop ->
                        LaptopCard(laptop, busy = busyName == laptop.label) { vm.connectTo(laptop) }
                    }
                    if (ui.nearby.isEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            LoadingIndicator(Modifier.size(36.dp))
                            Text("Looking for laptops with PuppeTier…", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                        }
                    }
                }
                if (ui.nearby.isEmpty()) HowToCard(friendly.color)
                Card(
                    onClick = vm::openKeyboard,
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Icon(painterResource(R.drawable.ic_bluetooth), null, tint = colors.primary)
                        Column(Modifier.weight(1f)) {
                            Text("Laptop without PuppeTier?", style = MaterialTheme.typography.titleSmall)
                            Text("Use this phone as a Bluetooth keyboard instead", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                        Icon(painterResource(R.drawable.ic_next), null, tint = colors.onSurfaceVariant)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun HomeMenu(vm: RemoteViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more), contentDescription = "More") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(20.dp)) {
            DropdownMenuItem(text = { Text("Use as a Bluetooth keyboard") }, onClick = { open = false; vm.openKeyboard() })
            DropdownMenuItem(text = { Text("Connect over Wi-Fi (advanced)") }, onClick = { open = false; vm.openWifi() })
        }
    }
}

@Composable
private fun LinkCard(state: LinkState, phoneName: String, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    when (state) {
        LinkState.Idle -> Spacer(Modifier.height(0.dp))
        is LinkState.Connecting -> BusyCard("Connecting to ${state.laptop}…", "Keep this phone near the laptop.")
        is LinkState.WaitingForAllow -> {
            val accent = hexColor(state.color) ?: colors.primary
            Card(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        LoadingIndicator(Modifier.size(44.dp), color = accent)
                        Column(Modifier.weight(1f)) {
                            Text("Click Allow on ${state.laptop}", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "The laptop is asking if $phoneName can control its slides. You only do this once.",
                                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                            )
                        }
                    }
                    TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.End)) { Text("Cancel") }
                }
            }
        }
        is LinkState.Blocked -> InfoCard(
            "${state.laptop} said no",
            "Someone clicked Block on the laptop. To try again, open PuppeTier on the laptop and click Forget next to $phoneName.",
            action = "OK", onAction = onCancel,
        )
        is LinkState.Failed -> InfoCard("That didn't work", state.message, action = "OK", onAction = onCancel)
    }
}

@Composable
private fun LaptopCard(laptop: NearbyLaptop, busy: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val accent = hexColor(laptop.color) ?: colors.primary
    val shape = rememberPolygonShape(MaterialShapes.Cookie9Sided)
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.14f).compositeOver(colors.surfaceContainerLow)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(56.dp).clip(shape).background(accent), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_laptop), null, tint = contentColorOn(accent))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    laptop.name ?: laptop.label,
                    style = MaterialTheme.typography.titleLarge,
                    color = if (laptop.name != null) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        busy -> "Connecting…"
                        laptop.pc != null -> "${laptop.pc} · tap to connect"
                        else -> "Tap to connect"
                    },
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                )
            }
            if (busy) LoadingIndicator(Modifier.size(36.dp), color = accent)
            else Box(Modifier.size(40.dp).clip(CircleShape).background(accent.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_next), null, tint = colors.onSurface, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** First time here: three short steps, numbered in this phone's colour. */
@Composable
private fun HowToCard(accent: Color) {
    val colors = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Don't see your laptop?", style = MaterialTheme.typography.titleMedium)
            Step(1, "Get PuppeTier for Windows on the laptop", "Double-click it. It shows a name like “Orange Guava”.", accent)
            Step(2, "Turn Bluetooth on, on both", "No pairing and no Wi-Fi needed.", accent)
            Step(3, "Tap the laptop's name here", "The first time, click Allow on the laptop.", accent)
        }
    }
}

@Composable
private fun Step(number: Int, title: String, body: String, accent: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Black), color = contentColorOn(accent))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
