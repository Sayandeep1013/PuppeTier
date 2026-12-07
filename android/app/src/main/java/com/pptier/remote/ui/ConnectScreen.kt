@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.pptier.remote.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pptier.remote.R
import com.pptier.remote.UiState
import com.pptier.remote.net.Laptop

/** Advanced: the older Wi-Fi helper (node server.js) found on the local network, or typed in by address. */
@Composable
fun ConnectScreen(
    ui: UiState,
    onPick: (Laptop) -> Unit,
    onManual: (String) -> Unit,
    onPin: (String) -> Unit,
    onDismissPin: () -> Unit,
    onBluetooth: () -> Unit,
    contentPadding: PaddingValues,
) {
    var address by rememberSaveable { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        TopAppBar(
            title = { Text("Connect over Wi-Fi") },
            navigationIcon = {
                IconButton(onClick = onBluetooth, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_back), contentDescription = "Back to laptops nearby")
                }
            },
            windowInsets = WindowInsets(0),
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Space.Edge, end = Space.Edge, bottom = Space.Section),
            verticalArrangement = Arrangement.spacedBy(Space.Gap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                HeroShape(size = 144.dp, color = colors.primary, searching = ui.scanning) {
                    Icon(painterResource(R.drawable.ic_wifi), null, modifier = Modifier.size(40.dp))
                }
            }
            item {
                Text(
                    "For the older Wi-Fi helper (node server.js). Keep the phone and laptop on the same Wi-Fi, or connect the laptop to this phone's hotspot.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            item {
                AnimatedContent(
                    targetState = ui.laptops.isEmpty(),
                    transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.9f)) togetherWith fadeOut() },
                    label = "searching",
                ) { empty ->
                    if (empty) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Space.Gap),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        ) {
                            LoadingIndicator(Modifier.size(40.dp))
                            Text("Looking on this Wi-Fi…", style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant)
                        }
                    } else {
                        SectionHeader("Found on this Wi-Fi")
                    }
                }
            }
            items(ui.laptops, key = { it.host }) { laptop ->
                WifiLaptopCard(
                    laptop = laptop,
                    connecting = ui.connecting?.host == laptop.host,
                    enabled = ui.connecting == null,
                    onClick = { onPick(laptop) },
                    modifier = Modifier.animateItem(),
                )
            }
            item { SectionHeader("Or type its address", Modifier.padding(top = 8.dp)) }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.Gap)) {
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("Address in the laptop window") },
                        placeholder = { Text("192.168.0.100") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { if (address.isNotBlank()) onManual(address) }),
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        onClick = { onManual(address) },
                        enabled = address.isNotBlank() && ui.connecting == null,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.heightIn(min = 56.dp),
                    ) { Text("Connect") }
                }
            }
        }
    }

    ui.askPinFor?.let { laptop -> PinDialog(laptop, ui.pinError, onPin, onDismissPin) }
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
                Text(laptop.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            Column(verticalArrangement = Arrangement.spacedBy(Space.Gap)) {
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
