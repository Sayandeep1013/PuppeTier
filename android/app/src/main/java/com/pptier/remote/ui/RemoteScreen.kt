@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.pptier.remote.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.pptier.remote.R
import com.pptier.remote.RemoteViewModel
import com.pptier.remote.UiState
import com.pptier.remote.net.PollInfo
import com.pptier.remote.net.RemoteView
import com.pptier.remote.net.Way
import kotlinx.coroutines.delay
import kotlin.math.ceil

private val PollColors = listOf(Color(0xFFE5293C), Color(0xFF3240E6), Color(0xFFF2B51D), Color(0xFF2FB34A))
private val Letters = listOf("A", "B", "C", "D", "E", "F")

/** An action that needs a "yes" first, because the audience would see it. */
private data class Ask(val title: String, val body: String, val confirm: String, val icon: Int, val action: () -> Unit)

private fun askToLeave(laptop: String, live: Boolean, vm: RemoteViewModel) = Ask(
    "Leave $laptop?",
    if (live) "The slideshow keeps running on the laptop, but this phone stops controlling it." else "This phone stops controlling the laptop until you connect again.",
    "Switch laptop", R.drawable.ic_swap, vm::switchLaptop,
)

@Composable
fun RemoteScreen(ui: UiState, vm: RemoteViewModel, contentPadding: PaddingValues) {
    val view = ui.view
    val colors = MaterialTheme.colorScheme
    val hostView = LocalView.current

    // Every press (screen or volume key) bumps a counter that drives the button animations, with a tap you can feel.
    var nextSignal by remember { mutableIntStateOf(0) }
    var backSignal by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        vm.presses.collect { cmd ->
            if (cmd == "next") nextSignal++ else backSignal++
            hostView.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
            )
        }
    }

    var picked by remember { mutableStateOf<Int?>(null) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var about by remember { mutableStateOf(false) }
    LaunchedEffect(view?.slidesKey) { picked = null }
    // Back closes a preview first. Leaving the laptop drops the connection, so that gets a question.
    BackHandler {
        when {
            picked != null -> picked = null
            view == null -> vm.switchLaptop()
            else -> ask = askToLeave(ui.laptop?.name ?: view.host, view.ready, vm)
        }
    }

    val background by animateColorAsState(
        when {
            // Keys mode: the phone only pressed a key and can't know what the screen shows.
            view == null || !view.blank || view.isKeys -> colors.surface
            // Black only behind light text.
            colors.surface.luminance() > 0.5f -> colors.surfaceDim
            else -> Color(0xFF050505)
        },
        MaterialTheme.motionScheme.slowEffectsSpec(), label = "bg",
    )

    Box(Modifier.fillMaxSize().background(background)) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(contentPadding)) {
            if (view == null) {
                Waiting(ui.laptop?.name ?: "the laptop", hexColor(ui.laptopColor) ?: colors.primary, onCancel = vm::switchLaptop)
                return@BoxWithConstraints
            }
            val wide = maxWidth > maxHeight && maxWidth >= 560.dp
            // Large text on a small phone: whatever doesn't fit above NEXT and BACK scrolls.
            val short = maxHeight < 560.dp * LocalDensity.current.fontScale
            val veryShort = isVeryShort(maxHeight)
            val tight = isTight(if (wide) (maxWidth - Space.Edge * 3) * 0.575f else maxWidth - Space.Edge * 2)
            val thumbLoader: suspend (Int) -> ImageBitmap? = { i -> vm.thumb(i, view.slidesKey) }
            val onTile: (Int) -> Unit = { i -> if (picked == i) { vm.goTo(i); picked = null } else picked = i }
            val top: @Composable () -> Unit = {
                TopBar(ui, view, vm, tight, onAsk = { ask = it }, onAbout = { about = true })
            }
            val info: @Composable (Modifier, (@Composable () -> Unit)?) -> Unit = { m, inner ->
                InfoPane(
                    view, ui.clockOffset, picked, thumbLoader, vm, onClosePreview = { picked = null }, modifier = m, compact = wide, online = ui.online,
                    before = { if (veryShort) top(); if (short) ReconnectingBanner(ui) }, inner = inner,
                )
            }
            val strip: @Composable () -> Unit = { if (view.slides.isNotEmpty()) SlideStrip(view, picked, thumbLoader, onTile) }
            val dim = !ui.online

            if (wide) {
                // Landscape: the buttons fill the left half, everything else is on the right.
                Row(
                    Modifier.fillMaxSize().padding(horizontal = Space.Edge, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(Space.Edge),
                ) {
                    PressButtons(nextSignal, backSignal, vm, dim, Modifier.weight(0.85f).fillMaxHeight())
                    Column(Modifier.weight(1.15f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!veryShort) top()
                        if (!short) ReconnectingBanner(ui)
                        // Sideways there's little height: the strip scrolls with the cards, so the current slide gets the room.
                        info(Modifier.weight(1f).fillMaxWidth(), strip)
                    }
                }
            } else {
                // Portrait: info on top, NEXT and BACK under the thumb at the bottom.
                // With no slide pictures to show (keys mode), NEXT and BACK take the room instead of leaving it empty.
                val rich = view.slides.isNotEmpty()
                val buttonsHeight by animateDpAsState(
                    if (rich || short) (maxHeight * 0.34f).coerceIn(176.dp, 320.dp) else (maxHeight * 0.58f).coerceIn(240.dp, 560.dp),
                    MaterialTheme.motionScheme.defaultSpatialSpec(), label = "buttons",
                )
                Column(Modifier.fillMaxSize().padding(horizontal = Space.Edge).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!veryShort) top()
                    if (!short) ReconnectingBanner(ui)
                    info(Modifier.weight(1f).fillMaxWidth(), if (short) strip else null)
                    if (!short) strip()
                    PressButtons(nextSignal, backSignal, vm, dim, Modifier.fillMaxWidth().height(buttonsHeight))
                }
            }
        }
    }

    ask?.let { a -> ConfirmDialog(a.title, a.body, a.confirm, a.icon, onConfirm = a.action, onDismiss = { ask = null }) }
    if (about) AboutSheet(vm, live = view?.ready == true, onDismiss = { about = false })
}

// ---------------------------------------------------------------- top bar

@Composable
private fun TopBar(ui: UiState, view: RemoteView, vm: RemoteViewModel, tight: Boolean, onAsk: (Ask) -> Unit, onAbout: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    val live = view.ready
    val laptop = ui.laptop?.name ?: view.host
    val status = when {
        !ui.online -> "Reconnecting…"
        view.blank && !view.isKeys -> "Screen is blank"
        view.isKeys && view.ready -> "Keys go to ${view.keysApp ?: "the laptop"}"
        view.ready -> "Live on the big screen"
        else -> "Not showing yet"
    }
    if (tight) TalkTimer(view.startedAt, ui.clockOffset)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StatusDot(ui.online)
        Column(Modifier.weight(1f).padding(start = 4.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(laptop, style = MaterialTheme.typography.titleMedium, maxLines = if (tight) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                // Which way this phone is connected, small: it only matters when something's wrong.
                if (ui.online) ui.way?.let { way ->
                    Icon(
                        painterResource(if (way == Way.Bluetooth) R.drawable.ic_bluetooth else R.drawable.ic_wifi),
                        contentDescription = "Connected over ${way.label}",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            AnimatedContent(
                targetState = status,
                transitionSpec = { (fadeIn() + slideInVertically { it / 2 }) togetherWith (fadeOut() + slideOutVertically { -it / 2 }) },
                label = "status",
            ) { Text(it, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, maxLines = if (tight) 3 else 1, overflow = TextOverflow.Ellipsis) }
        }
        if (!tight) TalkTimer(view.startedAt, ui.clockOffset)
        FilledIconToggleButton(
            checked = view.blank && !view.isKeys,
            onCheckedChange = { vm.send("blank") },
            enabled = view.ready,
            shapes = IconButtonDefaults.toggleableShapes(),
            colors = IconButtonDefaults.filledIconToggleButtonColors(
                checkedContainerColor = colors.secondary, checkedContentColor = colors.onSecondary,
            ),
        ) {
            Icon(
                painterResource(R.drawable.ic_blank),
                contentDescription = when {
                    view.isKeys -> "Blank the big screen, or show it again"
                    view.blank -> "Show the slides again"
                    else -> "Blank the big screen"
                },
            )
        }
        Box {
            IconButton(onClick = { menu = true }, shapes = IconButtonDefaults.shapes()) {
                Icon(painterResource(R.drawable.ic_more), contentDescription = "More options")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = MaterialTheme.shapes.large) {
                MenuItem("Restart the timer", R.drawable.ic_replay, enabled = view.startedAt != null, onClick = { menu = false; vm.send("timer") })
                if (!view.isKeys && view.total > 1) {
                    MenuItem("Back to the first slide", R.drawable.ic_first_page, onClick = {
                        menu = false
                        if (live) onAsk(Ask("Back to slide 1?", "Everyone watching jumps back to the first slide.", "Go to slide 1", R.drawable.ic_first_page) { vm.send("reset") })
                        else vm.send("reset")
                    })
                }
                if (live) {
                    MenuItem("End the slideshow", R.drawable.ic_stop, onClick = {
                        menu = false
                        onAsk(Ask("End the slideshow?", "The big screen goes back to the laptop's desktop.", "End slideshow", R.drawable.ic_stop) { vm.send("stop") })
                    })
                }
                MenuItem(
                    "Volume buttons = Next/Back", R.drawable.ic_volume,
                    trailing = { Switch(checked = ui.volumeKeys, onCheckedChange = null) },
                    onClick = { vm.setVolumeKeys(!ui.volumeKeys) },
                )
                HorizontalDivider()
                MenuItem("Switch laptop", R.drawable.ic_swap, onClick = {
                    menu = false
                    if (live) onAsk(askToLeave(laptop, live = true, vm))
                    else vm.switchLaptop()
                })
                MenuItem("Use as a Bluetooth keyboard", R.drawable.ic_bluetooth, onClick = {
                    menu = false
                    if (live) onAsk(Ask("Switch to keyboard mode?", "This phone stops controlling $laptop through PuppeTier.", "Switch", R.drawable.ic_bluetooth, vm::openKeyboard))
                    else vm.openKeyboard()
                })
                MenuItem("About and updates", R.drawable.ic_info, onClick = { menu = false; onAbout() })
            }
        }
    }
}

@Composable
private fun ReconnectingBanner(ui: UiState) {
    val colors = MaterialTheme.colorScheme
    AnimatedVisibility(!ui.online, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Surface(shape = MaterialTheme.shapes.large, color = colors.errorContainer, contentColor = colors.onErrorContainer, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.Gap)) {
                LoadingIndicator(Modifier.size(28.dp), color = colors.onErrorContainer)
                Text(
                    ui.reconnectHint?.let { "The connection dropped. $it" }
                        ?: "Reconnecting to ${ui.laptop?.name ?: "the laptop"}. ${if (ui.way == Way.Wifi) "Stay on the same network" else "Keep the phone close"}; presses work again in a moment. If the laptop went to sleep, wake it up.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
internal fun StatusDot(ok: Boolean) {
    val colors = MaterialTheme.colorScheme
    val color by animateColorAsState(if (ok) Color(0xFF2FB34A) else colors.outline, label = "dot")
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(ok) {
        while (true) {
            pulse.animateTo(1.6f, spring(dampingRatio = 0.9f, stiffness = 60f))
            pulse.snapTo(1f)
            delay(if (ok) 1800 else 900)
        }
    }
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(12.dp).graphicsLayer { scaleX = pulse.value; scaleY = pulse.value; alpha = (1.6f - pulse.value) / 0.6f }.background(color.copy(alpha = 0.35f), CircleShape))
        Box(Modifier.size(12.dp).background(color, CircleShape))
    }
}

@Composable
internal fun TalkTimer(startedAt: Long?, offset: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(250) } }
    val total = if (startedAt == null) 0L else ((now + offset - startedAt) / 1000).coerceAtLeast(0)
    val h = total / 3600; val m = (total % 3600) / 60; val s = total % 60
    val text = if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (startedAt == null) colors.surfaceContainerHigh else colors.secondaryContainer,
        contentColor = if (startedAt == null) colors.onSurfaceVariant else colors.onSecondaryContainer,
        modifier = Modifier.semantics { contentDescription = "Talk time ${m + h * 60} minutes $s seconds" },
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

// ---------------------------------------------------------------- info

@Composable
private fun InfoPane(
    view: RemoteView,
    offset: Long,
    picked: Int?,
    thumb: suspend (Int) -> ImageBitmap?,
    vm: RemoteViewModel,
    onClosePreview: () -> Unit,
    modifier: Modifier,
    compact: Boolean = false,
    online: Boolean = true,
    before: @Composable () -> Unit = {},
    inner: (@Composable () -> Unit)? = null,
) {
    var lastPicked by remember { mutableIntStateOf(0) }
    if (picked != null) lastPicked = picked
    val scroll = rememberScrollState()
    // A new slide on the big screen brings the current-slide card back into view.
    LaunchedEffect(view.slide, view.ready, online) { scroll.animateScrollTo(0) }
    Box(modifier) {
        Column(
            Modifier.fillMaxSize().fadingEdges(scroll, 12.dp).verticalScroll(scroll).padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(Space.Gap),
        ) {
            before()
            if (view.sources.deckAvailable) SourceSwitch(view.source) { vm.send("source", mapOf("source" to it)) }
            // While a deck is presenting, the picker would only push your notes down: it comes back when the show ends.
            else if (view.sources.canPick && !(view.isPowerPoint && view.ready)) ControlPicker(view) { vm.send("source", mapOf("source" to it)) }
            // A deck that's open but not presenting gets its Start button inside the Now card.
            val inlineStart = view.isPowerPoint && view.canStart
            AnimatedVisibility(!view.ready && !inlineStart, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                NotReadyCard(view) { vm.send("start") }
            }
            if (view.isKeys) {
                if (view.ready) KeysCard(view, vm)
            } else {
                NowCard(view, thumb, onStart = { vm.send("start") }, onStartHere = { vm.send("startHere") }, compact = compact)
                NextUpCard(view, thumb)
            }
            inner?.invoke()
            AnimatedVisibility(view.poll != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                view.poll?.let { PollCard(it, offset) }
            }
            if (view.notes.isNotBlank()) NotesCard(view.notes)
        }
        AnimatedVisibility(
            picked != null,
            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) + scaleIn(MaterialTheme.motionScheme.defaultSpatialSpec(), initialScale = 0.9f),
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + scaleOut(targetScale = 0.9f),
        ) {
            PreviewPanel(lastPicked, view, thumb, onShow = { vm.goTo(lastPicked); onClosePreview() }, onCancel = onClosePreview)
        }
    }
}

/** No deck is driven: the phone's buttons press presentation keys in the app in front on the laptop. */
@Composable
private fun KeysCard(view: RemoteView, vm: RemoteViewModel) {
    val colors = MaterialTheme.colorScheme
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.secondaryContainer, contentColor = colors.onSecondaryContainer),
    ) {
        CardColumn {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ShapeBadge(MaterialShapes.Cookie9Sided, colors.secondary, 56.dp) {
                    Icon(painterResource(R.drawable.ic_keyboard), null, Modifier.size(28.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text("BUTTONS PRESS KEYS IN", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.4.sp))
                    Text(view.keysApp ?: "the app in front", style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                "Works with Google Slides, Canva, PDFs and more. For slide pictures and notes, open your deck in PowerPoint or LibreOffice Impress.",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (view.note.isNotBlank()) Text(view.note, style = MaterialTheme.typography.titleSmall)
            // In a browser F5 would reload the page, so the laptop doesn't offer it there.
            if (!view.canStart) Text("Start the slideshow on the laptop. Then Next and Back work from here.", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (view.canStart) Button(onClick = { vm.send("start") }, shapes = ButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_play), null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Start (F5)")
                }
                OutlinedButton(onClick = { vm.send("stop") }, shapes = ButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_stop), null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("End (Esc)")
                }
            }
        }
    }
}

private fun shortApp(app: String) = if (app.startsWith("LibreOffice")) "Impress" else app

/** A deck is open on the laptop: choose between driving it, or pressing keys in the app in front. */
@Composable
private fun ControlPicker(view: RemoteView, onSelect: (String) -> Unit) {
    val slides = view.source == "ppt"
    TwoChoices({ m ->
        ToggleButton(
            checked = slides,
            onCheckedChange = { if (!slides) onSelect("slides") },
            shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
            modifier = m.heightIn(min = 48.dp).semantics { role = Role.RadioButton; selected = slides },
        ) {
            Icon(painterResource(R.drawable.ic_slides), null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(shortApp(view.sources.slidesApp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }, { m ->
        ToggleButton(
            checked = !slides,
            onCheckedChange = { if (slides) onSelect("keys") },
            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
            modifier = m.heightIn(min = 48.dp).semantics { role = Role.RadioButton; selected = !slides },
        ) {
            Icon(painterResource(R.drawable.ic_keyboard), null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(view.sources.frontApp?.let { "Keys · $it" } ?: "Keys", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    })
}

/** Two connected buttons side by side, or below each other when large text wouldn't fit. */
@Composable
private fun TwoChoices(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    }
}

@Composable
private fun SourceSwitch(source: String, onSelect: (String) -> Unit) {
    TwoChoices({ m ->
        ToggleButton(
            checked = source == "ppt",
            onCheckedChange = { if (source != "ppt") onSelect("ppt") },
            shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
            modifier = m.heightIn(min = 48.dp).semantics { role = Role.RadioButton; selected = source == "ppt" },
        ) { Text("PowerPoint", maxLines = 1) }
    }, { m ->
        ToggleButton(
            checked = source == "deck",
            onCheckedChange = { if (source != "deck") onSelect("deck") },
            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
            modifier = m.heightIn(min = 48.dp).semantics { role = Role.RadioButton; selected = source == "deck" },
        ) { Text("Interactive", maxLines = 1) }
    })
}

@Composable
private fun NotReadyCard(view: RemoteView, onStart: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer),
    ) {
        CardColumn {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (view.canStart) {
                    ShapeBadge(MaterialShapes.Cookie9Sided, colors.tertiary, 52.dp) { Icon(painterResource(R.drawable.ic_slides), null, Modifier.size(26.dp)) }
                } else {
                    LoadingIndicator(Modifier.size(52.dp), color = colors.onTertiaryContainer)
                }
                Text(view.hint.ifBlank { "Getting ready…" }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            if (view.canStart) {
                Button(onClick = onStart, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Icon(painterResource(R.drawable.ic_play), null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Start slideshow")
                }
            }
        }
    }
}

private data class Thumb(val loading: Boolean, val image: ImageBitmap?)

@Composable
private fun rememberThumb(view: RemoteView, index: Int, load: suspend (Int) -> ImageBitmap?): Thumb {
    val t by produceState(Thumb(true, null), view.slidesKey, index, view.thumbs) {
        value = if (!view.thumbs || index < 0 || index >= view.total) Thumb(false, null) else Thumb(false, load(index))
    }
    return t
}

/** A slide picture (or its title while there's no picture), with the slide number in a corner. */
@Composable
private fun SlidePicture(thumb: Thumb, title: String, number: Int?, corner: Dp, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    Box(modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(corner)).background(colors.surfaceContainerHighest)) {
        AnimatedContent(
            targetState = thumb,
            transitionSpec = { fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
            label = "picture",
        ) { t ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    t.image != null -> Image(t.image, "Slide picture: $title", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) // the whole slide, 4:3 too
                    t.loading -> LoadingIndicator(Modifier.size(32.dp))
                    else -> Text(
                        title, style = MaterialTheme.typography.labelLarge, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        }
        if (number != null) Tag("$number", Modifier.align(Alignment.TopStart))
    }
}

@Composable
private fun Tag(text: String, modifier: Modifier) {
    Box(
        modifier.padding(6.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
    ) { Text(text, color = Color.White, maxLines = 1, style = MaterialTheme.typography.labelMedium) }
}

/** What the audience sees right now: the slide, where you are in the deck, and its title. */
@Composable
private fun NowCard(
    view: RemoteView,
    thumb: suspend (Int) -> ImageBitmap?,
    onStart: () -> Unit,
    onStartHere: () -> Unit,
    compact: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh)) {
        CardColumn {
            if (view.isPowerPoint && view.deckName.isNotBlank()) {
                Text(
                    "${shortApp(view.app).uppercase()} · ${view.deckName}",
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.1.sp),
                    color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            // Above the picture: on most phones the bottom of this card is out of sight, and Start is what's needed first.
            val waiting = !view.ready && view.canStart
            AnimatedVisibility(waiting, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onStart,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.heightIn(min = ButtonDefaults.MediumContainerHeight),
                        contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
                    ) {
                        Icon(painterResource(R.drawable.ic_play), null, Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MediumContainerHeight)))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Start slideshow", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
                    }
                    if (view.slide > 0) {
                        OutlinedButton(
                            onClick = onStartHere,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.heightIn(min = ButtonDefaults.MediumContainerHeight),
                        ) { Text("From slide ${view.slide + 1}") }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (view.thumbs) {
                    // Held sideways the card is wide but short: a fixed-size picture leaves room for the title and Start.
                    SlidePicture(
                        rememberThumb(view, view.slide, thumb), view.title, null, 16.dp,
                        if (compact) Modifier.width(184.dp) else Modifier.weight(1.4f),
                    )
                }
                Column(
                    Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "Slide ${view.slide + 1} of ${view.total}" },
                ) {
                    Text("SLIDE", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.4.sp), color = colors.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.Bottom) {
                        AnimatedContent(
                            targetState = view.slide,
                            transitionSpec = {
                                val up = targetState > initialState
                                (slideInVertically(motion.defaultSpatialSpec()) { if (up) it else -it } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                                    (slideOutVertically(motion.defaultSpatialSpec()) { if (up) -it else it } + fadeOut(motion.fastEffectsSpec())) using
                                    SizeTransform(clip = false)
                            },
                            label = "counter",
                        ) { n ->
                            Text("${n + 1}", style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Black), color = colors.primary, maxLines = 1)
                        }
                        Text(
                            " / ${view.total}",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                }
            }
            AnimatedContent(
                targetState = view.title,
                transitionSpec = { (fadeIn(motion.defaultEffectsSpec()) + slideInHorizontally { it / 4 }) togetherWith fadeOut(motion.fastEffectsSpec()) },
                label = "title",
            ) { t ->
                Text(t.ifBlank { "Slide ${view.slide + 1}" }, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            AnimatedContent(
                targetState = waiting,
                transitionSpec = { (fadeIn(motion.defaultEffectsSpec()) + scaleIn(initialScale = 0.92f)) togetherWith fadeOut(motion.fastEffectsSpec()) },
                label = "hintOrProgress",
            ) { hint ->
                if (hint) {
                    Text(view.hint.ifBlank { "Ready when you are." }, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                } else if (view.total > 1) {
                    val progress by animateFloatAsState((view.slide + 1) / view.total.toFloat(), motion.defaultSpatialSpec(), label = "deck")
                    LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun NextUpCard(view: RemoteView, thumb: suspend (Int) -> ImageBitmap?) {
    if (view.nextLabel.isBlank()) return
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    // The next press moves to a new slide (rather than playing an animation on this one).
    // The laptop says which one that is, because a show skips hidden slides. Older versions don't say.
    val told = view.nextSlide >= 0
    val nextSlide = if (told) view.nextSlide else view.slide + 1
    val showsSlide = view.thumbs && view.step >= view.steps && nextSlide < view.total &&
        (told || view.slides.getOrNull(nextSlide)?.hidden != true)
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.secondaryContainer, contentColor = colors.onSecondaryContainer),
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (showsSlide) {
                SlidePicture(rememberThumb(view, nextSlide, thumb), view.slides.getOrNull(nextSlide)?.title.orEmpty(), nextSlide + 1, 12.dp, Modifier.width(104.dp))
            }
            Column(Modifier.weight(1f).animateContentSize(motion.defaultSpatialSpec())) {
                Text("NEXT PRESS SHOWS", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.4.sp, fontWeight = FontWeight.Black))
                Spacer(Modifier.height(4.dp))
                AnimatedContent(
                    targetState = view.nextLabel,
                    transitionSpec = {
                        (slideInHorizontally(motion.defaultSpatialSpec()) { it / 3 } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                            (slideOutHorizontally(motion.fastSpatialSpec()) { -it / 3 } + fadeOut(motion.fastEffectsSpec()))
                    },
                    label = "next",
                ) { Text(it.substringAfter(": ", it).takeIf { showsSlide } ?: it, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                if (view.steps > 0) {
                    Spacer(Modifier.height(12.dp))
                    val progress by animateFloatAsState(view.step / view.steps.toFloat(), motion.defaultSpatialSpec(), label = "steps")
                    LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    val what = if (view.isPowerPoint) "animations" else "reveals"
                    Text("${view.step} of ${view.steps} $what on this slide", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun PollCard(poll: PollInfo, offset: Long) {
    val colors = MaterialTheme.colorScheme
    Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val phase = listOf("Question is up", "Answers are showing", "Voting now. Call out the letters!", "Answer revealed").getOrElse(poll.phase) { "" }
                AnimatedContent(phase, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "phase", modifier = Modifier.weight(1f)) {
                    Text(it, style = MaterialTheme.typography.titleMedium)
                }
                AnimatedVisibility(poll.phase == 2, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) { Countdown(poll, offset) }
            }
            poll.options.forEachIndexed { i, text ->
                val revealed = poll.phase >= 3
                val win = i == poll.answer
                val dim by animateFloatAsState(if (revealed && !win) 0.35f else 1f, label = "dim")
                val pop by animateFloatAsState(if (revealed && win) 1.04f else 1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMediumLow), label = "pop")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer { scaleX = pop; scaleY = pop }
                        .alpha(if (poll.phase >= 1) dim else 0.5f)
                        .clip(MaterialTheme.shapes.large)
                        .background(PollColors[i % 4].copy(alpha = 0.18f))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(34.dp).background(PollColors[i % 4], CircleShape), contentAlignment = Alignment.Center) {
                        Text(Letters.getOrElse(i) { "?" }, color = Color.White, fontWeight = FontWeight.Black)
                    }
                    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (win) Text(if (revealed) "✓" else "answer", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                }
            }
        }
    }
}

@Composable
private fun Countdown(poll: PollInfo, offset: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(poll.endsAt) { while (true) withFrameMillis { now = System.currentTimeMillis() } }
    val totalMs = poll.seconds * 1000f
    val leftMs = poll.endsAt?.let { (it - (now + offset)).coerceAtLeast(0L) } ?: totalMs.toLong()
    Box(contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator(progress = { (leftMs / totalMs).coerceIn(0f, 1f) }, modifier = Modifier.size(72.dp))
        Text("${ceil(leftMs / 1000.0).toInt()}", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black))
    }
}

@Composable
private fun NotesCard(notes: String) {
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(true) }
    Card(
        onClick = { open = !open },
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
        modifier = Modifier.semantics { stateDescription = if (open) "Notes shown" else "Notes hidden" },
    ) {
        Column(Modifier.fillMaxWidth().padding(Space.Card).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())) {
            Text(
                if (open) "YOUR NOTES · tap to hide" else "YOUR NOTES · tap to show",
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp),
                color = colors.primary,
            )
            if (open) {
                Spacer(Modifier.height(8.dp))
                Text(notes, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

// ---------------------------------------------------------------- buttons

@Composable
private fun PressButtons(nextSignal: Int, backSignal: Int, vm: RemoteViewModel, dim: Boolean, modifier: Modifier) {
    Column(modifier.alpha(if (dim) 0.55f else 1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PressButton("NEXT", "Next slide", R.drawable.ic_next, primary = true, signal = nextSignal, onPress = { vm.send("next") }, Modifier.weight(2f).fillMaxWidth())
        PressButton("BACK", "Previous slide", R.drawable.ic_back, primary = false, signal = backSignal, onPress = { vm.send("back") }, Modifier.weight(1f).fillMaxWidth())
    }
}

/**
 * Fires the moment a finger lands (no waiting for release), because a presenter wants the slide to move *now*.
 * While held its corners tighten like a Material expressive button; each press bounces it and morphs its badge
 * into the next Material shape.
 */
@Composable
internal fun PressButton(label: String, description: String, icon: Int, primary: Boolean, signal: Int, onPress: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    // NEXT is the hero; BACK stays calm and neutral.
    val container = if (primary) colors.primary else colors.surfaceContainerHighest
    val content = if (primary) colors.onPrimary else colors.onSurface
    val currentOnPress by rememberUpdatedState(onPress)
    var held by remember { mutableStateOf(false) }
    val corner by animateDpAsState(if (held) 20.dp else 44.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "corner")
    val bounce = remember { Animatable(1f) }
    LaunchedEffect(signal) {
        if (signal > 0) {
            bounce.snapTo(0.95f)
            bounce.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 420f))
        }
    }
    BoxWithConstraints(
        modifier
            .heightIn(min = 56.dp)
            .graphicsLayer { scaleX = bounce.value; scaleY = bounce.value }
            .clip(RoundedCornerShape(corner))
            .background(container)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    held = true
                    currentOnPress()
                    tryAwaitRelease()
                    held = false
                })
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = description
                onClick(label = description) { currentOnPress(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        val badge: Dp = (minOf(maxWidth * 0.3f, maxHeight * 0.62f)).coerceIn(36.dp, 112.dp)
        Row(
            Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        ) {
            MorphingBadge(signal = signal, size = badge, color = content.copy(alpha = 0.16f)) {
                Icon(painterResource(icon), contentDescription = null, tint = content, modifier = Modifier.size(badge * 0.46f))
            }
            val style = if (primary) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineLarge
            Text(
                label,
                style = style.copy(lineHeight = 1.15.em), // follows the size, so the word isn't cut when it shrinks
                color = content,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = style.fontSize),
            )
        }
    }
}

// ---------------------------------------------------------------- slide strip + preview

@Composable
private fun SlideStrip(view: RemoteView, picked: Int?, thumb: suspend (Int) -> ImageBitmap?, onTap: (Int) -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(view.slide, view.slidesKey) {
        if (view.slides.isNotEmpty()) state.animateScrollToItem((view.slide - 1).coerceAtLeast(0))
    }
    Column {
        Text(
            if (picked == null) "Tap a slide to preview it · tap again to show everyone" else "Tap it again to show everyone",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
            itemsIndexed(view.slides, key = { i, _ -> "${view.slidesKey}#$i" }) { i, s ->
                SlideTile(
                    index = i, title = s.title, hidden = s.hidden, current = i == view.slide, picked = i == picked,
                    useThumb = view.thumbs, thumbKey = view.slidesKey, thumb = thumb,
                    onClick = { onTap(i) }, modifier = Modifier.width(116.dp).animateItem(),
                )
            }
        }
    }
}

@Composable
private fun SlideTile(
    index: Int,
    title: String,
    hidden: Boolean,
    current: Boolean,
    picked: Boolean,
    useThumb: Boolean,
    thumbKey: String,
    thumb: suspend (Int) -> ImageBitmap?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    big: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val borderColor by animateColorAsState(
        when { picked -> colors.tertiary; current -> colors.primary; else -> Color.Transparent }, label = "border",
    )
    val corner = if (big) 20.dp else 12.dp
    val fade = if (hidden && !big) 0.45f else 1f
    val img by produceState<ImageBitmap?>(null, thumbKey, index, useThumb) { value = if (useThumb) thumb(index) else null }
    Box(
        modifier
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(corner))
            .border(BorderStroke(3.dp, borderColor), RoundedCornerShape(corner))
            .background(if (current && img == null) colors.primaryContainer else colors.surfaceContainerHighest)
            .clickable(
                role = Role.Button,
                onClickLabel = if (big) "Show everyone" else if (picked) "Show everyone" else "Preview",
                onClick = onClick,
            )
            .semantics {
                contentDescription = "Slide ${index + 1}: $title" + (if (hidden) ", hidden in the slideshow" else "") + (if (current) ", on screen now" else "")
                selected = current
            },
    ) {
        if (img != null) {
            Image(img!!, null, Modifier.fillMaxSize().alpha(fade), contentScale = ContentScale.Fit)
        } else {
            Text(
                title,
                style = if (big) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.labelMedium,
                color = if (current) colors.onPrimaryContainer else colors.onSurface,
                maxLines = if (big) 3 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = if (big) 20.dp else 8.dp).alpha(fade),
            )
        }
        Tag("${index + 1}", Modifier.align(Alignment.TopStart))
        if (hidden) Tag("Hidden", Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun PreviewPanel(index: Int, view: RemoteView, thumb: suspend (Int) -> ImageBitmap?, onShow: () -> Unit, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val title = view.slides.getOrNull(index)?.title.orEmpty()
    Card(
        Modifier.fillMaxSize(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(Space.Gap)) {
            Text(
                "PREVIEW · ONLY ON THIS PHONE · SLIDE ${index + 1} OF ${view.total}",
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.1.sp),
                color = colors.tertiary,
            )
            SlideTile(index, title, hidden = view.slides.getOrNull(index)?.hidden == true, current = false, picked = true, useThumb = view.thumbs, thumbKey = view.slidesKey, thumb = thumb, onClick = onShow, modifier = Modifier.fillMaxWidth(), big = true)
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onShow,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.heightIn(min = ButtonDefaults.MediumContainerHeight),
                    contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
                ) { Text("Show everyone", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight)) }
                OutlinedButton(
                    onClick = onCancel,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.heightIn(min = ButtonDefaults.MediumContainerHeight),
                ) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun Waiting(name: String, color: Color, onCancel: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.Section),
        verticalArrangement = Arrangement.spacedBy(Space.Section, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HeroShape(size = 168.dp, color = color, searching = true) {
            Icon(painterResource(R.drawable.ic_laptop), null, Modifier.size(44.dp))
        }
        Text("Connecting to $name…", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        OutlinedButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
    }
}
