@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.pptier.remote.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pptier.remote.BuildConfig
import com.pptier.remote.R
import com.pptier.remote.RemoteViewModel
import com.pptier.remote.update.AppUpdater
import com.pptier.remote.update.UpdateState

/** One spacing scale for every screen. */
object Space {
    /** Left and right edge of every screen. */
    val Edge = 16.dp
    /** Between cards and rows. */
    val Gap = 12.dp
    /** Inside cards. */
    val Card = 20.dp
    /** Before a new section. */
    val Section = 24.dp
}

/** A Material expressive shape (cookie, clover, sunny…) filled with [color], content centred and readable on it. */
@Composable
fun ShapeBadge(
    shape: RoundedPolygon,
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) {
    Box(modifier.size(size).clip(shape.toShape()).background(color), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides contentColorOn(color)) { content() }
    }
}

/** A top bar's title: smaller or on two lines rather than cut off, on narrow phones and with large text. */
@Composable
internal fun BarTitle(text: String) {
    val style = MaterialTheme.typography.titleLarge
    Text(
        text,
        style = style.copy(lineHeight = 1.15.em),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize),
        modifier = Modifier.heightIn(max = 60.dp),
    )
}

/** Less room than a top row with a timer and buttons needs: it goes on two lines then. */
@Composable
internal fun isTight(width: Dp): Boolean = width < 300.dp * LocalDensity.current.fontScale

/** Too low to keep the top row in place above the scrolling part: it scrolls along then. */
@Composable
internal fun isVeryShort(height: Dp): Boolean = height < 330.dp * LocalDensity.current.fontScale

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.fillMaxWidth().padding(top = 8.dp).semantics { heading() },
    )
}

/** Something needs the user: a title, one sentence, one clear action. */
@Composable
internal fun InfoCard(
    title: String,
    body: String,
    action: String,
    onAction: () -> Unit,
    icon: Int = R.drawable.ic_info,
    secondaryAction: String? = null,
    onSecondary: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.secondaryContainer, contentColor = colors.onSecondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Space.Card), verticalArrangement = Arrangement.spacedBy(Space.Gap)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.Gap)) {
                ShapeBadge(MaterialShapes.Cookie9Sided, colors.secondary, 44.dp) {
                    Icon(painterResource(icon), null, Modifier.size(22.dp))
                }
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            }
            Text(body, style = MaterialTheme.typography.bodyLarge)
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (secondaryAction != null) TextButton(onClick = onSecondary, shapes = ButtonDefaults.shapes()) { Text(secondaryAction) }
                Button(onClick = onAction, shapes = ButtonDefaults.shapes()) { Text(action) }
            }
        }
    }
}

/** Something is happening: an expressive loading shape, what it is, and how to stop it if that makes sense. */
@Composable
internal fun BusyCard(
    title: String,
    body: String,
    onCancel: (() -> Unit)? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    /** Digits to compare with the laptop's screen, shown large. */
    code: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh, contentColor = colors.onSurface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Space.Card), verticalArrangement = Arrangement.spacedBy(Space.Gap)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ContainedLoadingIndicator(Modifier.size(52.dp), indicatorColor = contentColorOn(accent), containerColor = accent)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            if (code != null) {
                Text(
                    code,
                    style = MaterialTheme.typography.displayMedium.copy(letterSpacing = 8.sp),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = code.toList().joinToString(" ") },
                )
            }
            if (onCancel != null) {
                OutlinedButton(onClick = onCancel, shapes = ButtonDefaults.shapes(), modifier = Modifier.align(Alignment.End)) { Text("Cancel") }
            }
        }
    }
}

/** A clear question before anything that changes what the audience sees or drops the connection. */
@Composable
internal fun ConfirmDialog(
    title: String,
    body: String,
    confirm: String,
    icon: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(icon), null) },
        title = { Text(title, textAlign = TextAlign.Center) },
        text = { Text(body, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { Button(onClick = { onDismiss(); onConfirm() }, shapes = ButtonDefaults.shapes()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}

/** A menu row with its icon. */
@Composable
internal fun MenuItem(text: String, icon: Int, onClick: () -> Unit, enabled: Boolean = true, trailing: (@Composable () -> Unit)? = null) {
    DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(painterResource(icon), null) },
        trailingIcon = trailing,
        enabled = enabled,
        onClick = onClick,
    )
}

/** True when there's something about updates worth a card on the home screen. */
internal fun UpdateState.worthShowing() = when (this) {
    is UpdateState.Available, is UpdateState.Downloading, is UpdateState.NeedsPermission,
    is UpdateState.Installing, UpdateState.ReadyToRestart -> true
    is UpdateState.Failed -> version != null
    else -> false
}

/**
 * The update, at every step: found → downloading → Android's confirmation → done (or what went wrong).
 * While a slideshow is live it only says it's there.
 */
@Composable
internal fun UpdateCard(state: UpdateState, updater: AppUpdater, live: Boolean) {
    val colors = MaterialTheme.colorScheme
    val activity = LocalActivity.current as? ComponentActivity
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(Space.Card).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
            verticalArrangement = Arrangement.spacedBy(Space.Gap),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.Gap)) {
                if (state is UpdateState.Installing) {
                    LoadingIndicator(Modifier.size(44.dp), color = colors.tertiary)
                } else {
                    ShapeBadge(MaterialShapes.Sunny, colors.tertiary, 44.dp) { Icon(painterResource(R.drawable.ic_download), null, Modifier.size(22.dp)) }
                }
                val version = when (state) {
                    is UpdateState.Available -> state.version
                    is UpdateState.Downloading -> state.version
                    is UpdateState.NeedsPermission -> state.version
                    is UpdateState.Installing -> state.version
                    is UpdateState.Failed -> state.version.orEmpty()
                    else -> ""
                }.let { if (it.isBlank()) "" else " v$it" }
                Text(
                    when (state) {
                        is UpdateState.Available -> "Update$version is ready"
                        is UpdateState.Downloading -> "Downloading$version…"
                        is UpdateState.NeedsPermission -> "Allow PuppeTier to update itself"
                        is UpdateState.Installing -> "Installing$version"
                        UpdateState.ReadyToRestart -> "Update downloaded"
                        is UpdateState.Failed -> "Update didn't finish"
                        else -> ""
                    },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
            }
            when (state) {
                is UpdateState.Available -> {
                    if (state.notes.isNotBlank()) Text(state.notes, style = MaterialTheme.typography.bodyMedium, maxLines = 4)
                    if (live) Text("Installing restarts PuppeTier, so it waits until you leave this laptop.", style = MaterialTheme.typography.bodyMedium)
                    Actions {
                        TextButton(onClick = updater::dismiss, shapes = ButtonDefaults.shapes()) { Text("Later") }
                        Button(onClick = { activity?.let(updater::install) }, enabled = !live && activity != null, shapes = ButtonDefaults.shapes()) {
                            Icon(painterResource(R.drawable.ic_download), null, Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                            Text("Update")
                        }
                    }
                }
                is UpdateState.Downloading -> {
                    val p by animateFloatAsState(state.progress, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "dl")
                    LinearWavyProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    Text("${(state.progress * 100).toInt()}% · you can keep using the app", style = MaterialTheme.typography.labelLarge)
                }
                is UpdateState.NeedsPermission -> {
                    Text(
                        "Android asks once: turn on “Allow from this source” for PuppeTier, then come back here.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Actions {
                        TextButton(onClick = updater::dismiss, shapes = ButtonDefaults.shapes()) { Text("Not now") }
                        Button(onClick = { activity?.let(updater::install) }, shapes = ButtonDefaults.shapes()) { Text("Open settings") }
                    }
                }
                is UpdateState.Installing -> Text(
                    if (updater.source == "GitHub") "Tap Update on Android's screen. PuppeTier reopens on the new version." else "Google Play is installing it.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                UpdateState.ReadyToRestart -> {
                    Text("Restart PuppeTier to finish. It takes a few seconds.", style = MaterialTheme.typography.bodyMedium)
                    Actions {
                        Button(onClick = updater::restart, enabled = !live, shapes = ButtonDefaults.shapes()) { Text("Restart now") }
                    }
                }
                is UpdateState.Failed -> {
                    Text(state.message, style = MaterialTheme.typography.bodyMedium)
                    Actions {
                        TextButton(onClick = updater::dismiss, shapes = ButtonDefaults.shapes()) { Text("Close") }
                        Button(onClick = { activity?.let(updater::install) }, enabled = !live, shapes = ButtonDefaults.shapes()) { Text("Try again") }
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun Actions(content: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

/** About PuppeTier: version, updates, this phone's name, help. */
@Composable
internal fun AboutSheet(vm: RemoteViewModel, live: Boolean, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val state by vm.updater.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val friendly = vm.bt.friendly
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.Section)
                .padding(bottom = Space.Section)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Space.Gap),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ShapeBadge(MaterialShapes.Cookie9Sided, friendly.color, 64.dp) {
                    Icon(painterResource(R.drawable.ic_phone), null, Modifier.size(28.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text("PuppeTier", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Version ${BuildConfig.VERSION_NAME} · updates from ${vm.updater.source}",
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                    )
                }
            }
            Text(
                "This phone shows up on laptops as ${friendly.text}.",
                style = MaterialTheme.typography.bodyLarge,
            )

            SectionHeader("Updates")
            when (val s = state) {
                UpdateState.Idle -> FilledTonalButton(onClick = vm.updater::check, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) {
                    Text("Check for updates")
                }
                UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.Gap)) {
                    LoadingIndicator(Modifier.size(40.dp))
                    Text("Checking for updates…", style = MaterialTheme.typography.bodyLarge)
                }
                is UpdateState.UpToDate -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.Gap)) {
                        ShapeBadge(MaterialShapes.Cookie6Sided, colors.primary, 40.dp) { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp)) }
                        Text("You have the newest version.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    }
                    TextButton(onClick = vm.updater::check, shapes = ButtonDefaults.shapes()) { Text("Check again") }
                }
                is UpdateState.Unavailable -> Text(s.reason, style = MaterialTheme.typography.bodyLarge)
                is UpdateState.Failed -> if (s.version == null) {
                    Text(s.message, style = MaterialTheme.typography.bodyLarge)
                    FilledTonalButton(onClick = vm.updater::check, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) { Text("Try again") }
                } else UpdateCard(s, vm.updater, live)
                else -> UpdateCard(s, vm.updater, live)
            }

            SectionHeader("Before a talk")
            Text(
                "Keep PuppeTier on screen and switch on Do Not Disturb. A call won't move the slides.",
                style = MaterialTheme.typography.bodyLarge,
            )

            SectionHeader("Help")
            OtherWayCard(
                icon = R.drawable.ic_code,
                title = "Set-up guide and laptop app",
                body = "Opens the PuppeTier page on GitHub",
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://$PAGE")))
                    }
                },
            )
            HorizontalDivider(Modifier.padding(top = 4.dp))
            Text(
                "No account, no ads, no tracking. PuppeTier talks to your laptop over Bluetooth or your own Wi-Fi, hotspot or cable, and only goes online to check for updates.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

/** A whole row that reacts to a tap, as a button for TalkBack. */
internal fun Modifier.clickableRow(onClick: () -> Unit): Modifier =
    this.heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick)

/** Fades the top and bottom of a scrolling area, so a card cut by the edge reads as "more below", not as a glitch. */
internal fun Modifier.fadingEdges(scroll: ScrollState, length: Dp = 24.dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val px = length.toPx()
        if (scroll.value > 0) {
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = px), blendMode = BlendMode.DstIn)
        }
        if (scroll.value < scroll.maxValue) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - px, endY = size.height),
                blendMode = BlendMode.DstIn,
            )
        }
    }

/** Card content padding used everywhere. */
@Composable
internal fun CardColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().padding(Space.Card), verticalArrangement = Arrangement.spacedBy(Space.Gap), content = content)
