@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.pptier.remote.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pptier.remote.R
import com.pptier.remote.UiState
import com.pptier.remote.net.Laptop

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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp, end = 20.dp,
            top = contentPadding.calculateTopPadding() + 24.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Row(Modifier.fillMaxWidth()) {
                TextButton(onClick = onBluetooth) {
                    Icon(painterResource(R.drawable.ic_back), null, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Laptops nearby")
                }
            }
        }
        item {
            IdleMorphingBlob(size = 150.dp, color = colors.primaryContainer) {
                Icon(painterResource(R.drawable.ic_laptop), null, tint = colors.onPrimaryContainer, modifier = Modifier.size(56.dp))
            }
        }
        item {
            Text("PuppeTier for Windows", style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
        }
        item {
            Text(
                "Open PuppeTier on your laptop for slide pictures, notes and interactive slides. Keep both on the same Wi-Fi, or connect the laptop to this phone's hotspot.",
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        LoadingIndicator(Modifier.size(40.dp))
                        Text("Looking on this Wi-Fi…", style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant)
                    }
                } else {
                    Text("Found", style = MaterialTheme.typography.labelLarge, color = colors.primary, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        items(ui.laptops, key = { it.host }) { laptop ->
            LaptopCard(
                laptop = laptop,
                connecting = ui.connecting?.host == laptop.host,
                onClick = { onPick(laptop) },
                modifier = Modifier.animateItem(),
            )
        }
        item { Spacer(Modifier.height(8.dp)) }
        item {
            Text(
                "Not showing up? Type the address the laptop window shows:",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    placeholder = { Text("192.168.0.100") },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onManual(address) }),
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = { onManual(address) }, enabled = address.isNotBlank()) { Text("Connect") }
            }
        }
    }

    ui.askPinFor?.let { laptop -> PinDialog(laptop, ui.pinError, onPin, onDismissPin) }
}

@Composable
private fun LaptopCard(laptop: Laptop, connecting: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    ElevatedCard(onClick = onClick, shape = RoundedCornerShape(28.dp), modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            MorphingBadge(signal = 0, size = 52.dp, color = colors.secondaryContainer) {
                Icon(painterResource(R.drawable.ic_laptop), null, tint = colors.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(laptop.name, style = MaterialTheme.typography.titleLarge)
                Text(laptop.host, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                androidx.compose.animation.AnimatedVisibility(connecting, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    LoadingIndicator(Modifier.size(36.dp))
                }
            }
        }
    }
}

@Composable
private fun PinDialog(laptop: Laptop, error: String?, onPin: (String) -> Unit, onDismiss: () -> Unit) {
    var pin by remember(laptop.host) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { IdleMorphingBlob(size = 56.dp, color = MaterialTheme.colorScheme.tertiaryContainer) },
        title = { Text("Connect to ${laptop.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Type the PIN shown in the laptop helper's window.")
                OutlinedTextField(
                    value = pin,
                    onValueChange = { v -> pin = v.filter { it.isDigit() }.take(8) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center),
                    shape = RoundedCornerShape(20.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (pin.isNotEmpty()) onPin(pin) }),
                    isError = error != null,
                    supportingText = { error?.let { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { Button(onClick = { onPin(pin) }, enabled = pin.isNotEmpty()) { Text("Connect") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
