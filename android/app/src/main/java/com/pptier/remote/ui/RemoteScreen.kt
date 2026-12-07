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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pptier.remote.R
import com.pptier.remote.RemoteViewModel
import com.pptier.remote.UiState
import com.pptier.remote.net.PollInfo
import com.pptier.remote.net.RemoteView
import kotlinx.coroutines.delay
import kotlin.math.ceil

private val PollColors = listOf(Color(0xFFE5293C), Color(0xFF3240E6), Color(0xFFF2B51D), Color(0xFF2FB34A))
private val Letters = listOf("A", "B", "C", "D", "E", "F")

@Composable
fun RemoteScreen(ui: UiState, vm: RemoteViewModel, contentPadding: PaddingValues) {
    val view = ui.view
    val colors = MaterialTheme.colorScheme
    val hostView = LocalView.current

    // Every press (screen or volume key) bumps a counter that drives the button animations.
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
    LaunchedEffect(view?.slidesKey) { picked = null }
    BackHandler(enabled = picked != null) { picked = null }

    val background by animateColorAsState(
        if (view?.blank == true) Color(0xFF050505) else colors.surface,
        MaterialTheme.motionScheme.slowEffectsSpec(), label = "bg",
    )

    Box(Modifier.fillMaxSize().background(background)) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            if (view == null) {
                Waiting(ui.laptop?.name ?: "laptop", hexColor(ui.laptopColor) ?: MaterialTheme.colorScheme.primary)
            } else {
                val wide = maxWidth > maxHeight && maxWidth >= 600.dp
                val thumbLoader: suspend (Int) -> ImageBitmap? = { i -> vm.thumb(i, view.slidesKey) }
                val onTile: (Int) -> Unit = { i ->
                    if (picked == i) { vm.goTo(i); picked = null } else picked = i
                }
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TopBar(ui, view, vm)
                    if (wide) {
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            PressButtons(nextSignal, backSignal, vm, Modifier.weight(0.9f).fillMaxHeight())
                            InfoPane(view, ui.clockOffset, picked, thumbLoader, vm, onClosePreview = { picked = null }, Modifier.weight(1.1f).fillMaxHeight())
                        }
                    } else {
                        InfoPane(view, ui.clockOffset, picked, thumbLoader, vm, onClosePreview = { picked = null }, Modifier.weight(1f).fillMaxWidth())
                        PressButtons(nextSignal, backSignal, vm, Modifier.fillMaxWidth().height(this@BoxWithConstraints.maxHeight * 0.36f))
                    }
                    if (view.slides.isNotEmpty()) SlideStrip(view, picked, thumbLoader, onTile)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- top bar

@Composable
private fun TopBar(ui: UiState, view: RemoteView, vm: RemoteViewModel) {
    val colors = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatusDot(ui.online && view.ready)
        Column(Modifier.weight(1f)) {
            Text(ui.laptop?.name ?: view.host, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            AnimatedContent(
                targetState = when { !ui.online -> "Reconnecting…"; view.blank -> "Screen is blank"; view.isKeys && view.ready -> "Keys go to ${view.keysApp ?: "the laptop"}"; view.ready -> "Live on the big screen"; else -> "Not showing yet" },
                transitionSpec = { (fadeIn() + slideInVertically { it / 2 }) togetherWith (fadeOut() + slideOutVertically { -it / 2 }) },
                label = "status",
            ) { Text(it, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant) }
        }
        TalkTimer(view.startedAt, ui.clockOffset)
        FilledTonalIconToggleButton(checked = view.blank, onCheckedChange = { vm.send("blank") }) {
            Icon(painterResource(R.drawable.ic_blank), contentDescription = "Blank the screen")
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(painterResource(R.drawable.ic_more), contentDescription = "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(20.dp)) {
                DropdownMenuItem(text = { Text("Restart the timer") }, onClick = { menu = false; vm.send("timer") })
                DropdownMenuItem(text = { Text("Back to the first slide") }, onClick = { menu = false; vm.send("reset") })
                if ((view.isPowerPoint && view.ready) || view.isKeys) {
                    DropdownMenuItem(text = { Text("End the slideshow") }, onClick = { menu = false; vm.send("stop") })
                }
                DropdownMenuItem(
                    text = { Text("Volume buttons = Next/Back") },
                    trailingIcon = { Switch(checked = ui.volumeKeys, onCheckedChange = null) },
                    onClick = { vm.setVolumeKeys(!ui.volumeKeys) },
                )
                HorizontalDivider()
                DropdownMenuItem(text = { Text("Switch laptop") }, onClick = { menu = false; vm.switchLaptop() })
                DropdownMenuItem(text = { Text("Use as a Bluetooth keyboard") }, onClick = { menu = false; vm.openKeyboard() })
            }
        }
    }
}

@Composable
internal fun StatusDot(ok: Boolean) {
    val colors = MaterialTheme.colorScheme
    val color by animateColorAsState(if (ok) Color(0xFF2FB34A) else colors.error, label = "dot")
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(ok) {
        while (true) {
            pulse.animateTo(1.6f, spring(dampingRatio = 0.9f, stiffness = 60f))
            pulse.snapTo(1f)
            delay(if (ok) 1800 else 600)
        }
    }
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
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
    Text(text, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black), color = MaterialTheme.colorScheme.secondary)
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
) {
    var lastPicked by remember { mutableIntStateOf(0) }
    if (picked != null) lastPicked = picked
    Box(modifier) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (view.sources.deckAvailable) SourceSwitch(view.source) { vm.send("source", mapOf("source" to it)) }
            // While a deck is presenting, the picker would only push your notes down: it comes back when the show ends.
            else if (view.sources.canPick && !(view.isPowerPoint && view.ready)) ControlPicker(view) { vm.send("source", mapOf("source" to it)) }
            // A deck that's open but not presenting gets its Start button inside the Now card, to save room.
            val inlineStart = view.isPowerPoint && view.canStart
            AnimatedVisibility(!view.ready && !inlineStart, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                NotReadyCard(view) { vm.send("start") }
            }
            if (view.isKeys) {
                if (view.ready) KeysCard(view, vm)
            } else {
                NowCard(view, thumb) { vm.send("start") }
                NextUpCard(view, thumb)
            }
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
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = colors.secondaryContainer, contentColor = colors.onSecondaryContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier.size(56.dp).clip(rememberPolygonShape(MaterialShapes.Cookie9Sided)).background(colors.secondary),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.ic_keyboard), null, tint = colors.onSecondary, modifier = Modifier.size(28.dp)) }
                Column(Modifier.weight(1f)) {
                    Text("BUTTONS PRESS KEYS IN", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.4.sp))
                    Text(view.keysApp ?: "the app in front", style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                "Works with Google Slides, Canva, PDFs and more. For slide pictures and notes, open your deck in PowerPoint or LibreOffice Impress.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.send("start") }) {
                    Icon(painterResource(R.drawable.ic_play), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start")
                }
                OutlinedButton(onClick = { vm.send("stop") }) {
                    Icon(painterResource(R.drawable.ic_stop), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("End")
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
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            ToggleButton(
                checked = slides,
                onCheckedChange = { onSelect("slides") },
                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
            ) {
                Icon(painterResource(R.drawable.ic_slides), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(shortApp(view.sources.slidesApp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            ToggleButton(
                checked = !slides,
                onCheckedChange = { onSelect("keys") },
                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
            ) {
                Icon(painterResource(R.drawable.ic_keyboard), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(view.sources.frontApp?.let { "Keys · $it" } ?: "Keys", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SourceSwitch(source: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        ToggleButton(
            checked = source == "ppt",
            onCheckedChange = { onSelect("ppt") },
            shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
            modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
        ) { Text("PowerPoint", maxLines = 1) }
        ToggleButton(
            checked = source == "deck",
            onCheckedChange = { onSelect("deck") },
            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
            modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
        ) { Text("Interactive", maxLines = 1) }
    }
}

@Composable
private fun NotReadyCard(view: RemoteView, onStart: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer),
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (view.canStart) {
                Box(
                    Modifier.size(52.dp).clip(rememberPolygonShape(MaterialShapes.Cookie9Sided)).background(colors.tertiary),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.ic_slides), null, tint = colors.onTertiary, modifier = Modifier.size(26.dp)) }
            } else {
                LoadingIndicator(Modifier.size(48.dp), color = colors.onTertiaryContainer)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(view.hint.ifBlank { "Getting ready…" }, style = MaterialTheme.typography.titleMedium)
                if (view.canStart) {
                    Button(onClick = onStart) {
                        Icon(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Start slideshow")
                    }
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
                    t.image != null -> Image(t.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    t.loading -> LoadingIndicator(Modifier.size(32.dp))
                    else -> Text(
                        title, style = MaterialTheme.typography.labelLarge, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        }
        if (number != null) {
            Box(
                Modifier.align(Alignment.TopStart).padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
            ) { Text("$number", color = Color.White, style = MaterialTheme.typography.labelSmall) }
        }
    }
}

/** What the audience sees right now: the slide, where you are in the deck, and its title. */
@Composable
private fun NowCard(view: RemoteView, thumb: suspend (Int) -> ImageBitmap?, onStart: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    Card(shape = RoundedCornerShape(32.dp), colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (view.isPowerPoint && view.deckName.isNotBlank()) {
                Text(
                    "${shortApp(view.app).uppercase()} · ${view.deckName}",
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.1.sp),
                    color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (view.thumbs) {
                    SlidePicture(rememberThumb(view, view.slide, thumb), view.title, null, 20.dp, Modifier.weight(1.35f))
                }
                Column(Modifier.weight(1f)) {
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
                            Text("${n + 1}", style = MaterialTheme.typography.displayLarge.copy(fontSize = 60.sp, fontWeight = FontWeight.Black), color = colors.primary)
                        }
                        Text(
                            " / ${view.total}",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 10.dp),
                        )
                    }
                }
            }
            AnimatedContent(
                targetState = view.title,
                transitionSpec = { (fadeIn(motion.defaultEffectsSpec()) + slideInHorizontally { it / 4 }) togetherWith fadeOut(motion.fastEffectsSpec()) },
                label = "title",
            ) { t ->
                Text(t, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            AnimatedContent(
                targetState = !view.ready && view.canStart,
                transitionSpec = { (fadeIn(motion.defaultEffectsSpec()) + scaleIn(initialScale = 0.92f)) togetherWith fadeOut(motion.fastEffectsSpec()) },
                label = "startOrProgress",
            ) { waiting ->
                if (waiting) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(view.hint.ifBlank { "Ready when you are" }, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Button(onClick = onStart, modifier = Modifier.height(52.dp)) {
                            Icon(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Start slideshow", style = MaterialTheme.typography.titleSmall)
                        }
                    }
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
    val nextSlide = view.slide + 1
    val showsSlide = view.thumbs && view.step >= view.steps && nextSlide < view.total
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = colors.secondaryContainer, contentColor = colors.onSecondaryContainer),
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (showsSlide) {
            SlidePicture(rememberThumb(view, nextSlide, thumb), view.slides.getOrNull(nextSlide)?.title.orEmpty(), nextSlide + 1, 14.dp, Modifier.width(104.dp))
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
                Spacer(Modifier.height(14.dp))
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
    Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh)) {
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
                        .clip(RoundedCornerShape(18.dp))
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
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())) {
            Text(if (open) "YOUR NOTES" else "YOUR NOTES · tap to show", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp), color = colors.primary)
            if (open) {
                Spacer(Modifier.height(6.dp))
                Text(notes, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

// ---------------------------------------------------------------- buttons

@Composable
private fun PressButtons(nextSignal: Int, backSignal: Int, vm: RemoteViewModel, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PressButton("NEXT", R.drawable.ic_next, primary = true, signal = nextSignal, onPress = { vm.send("next") }, Modifier.weight(2.2f).fillMaxWidth())
        PressButton("BACK", R.drawable.ic_back, primary = false, signal = backSignal, onPress = { vm.send("back") }, Modifier.weight(1f).fillMaxWidth())
    }
}

/**
 * Fires the moment a finger lands (no waiting for release). While held its corners tighten;
 * on each press it bounces and its badge morphs into the next expressive shape.
 */
@Composable
internal fun PressButton(label: String, icon: Int, primary: Boolean, signal: Int, onPress: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    // NEXT is the hero; BACK stays calm and neutral.
    val container = if (primary) colors.primary else colors.surfaceContainerHighest
    val content = if (primary) colors.onPrimary else colors.onSurface
    val currentOnPress by rememberUpdatedState(onPress)
    var held by remember { mutableStateOf(false) }
    val corner by animateDpAsState(if (held) 22.dp else 48.dp, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "corner")
    val bounce = remember { Animatable(1f) }
    LaunchedEffect(signal) {
        if (signal > 0) {
            bounce.snapTo(0.94f)
            bounce.animateTo(1f, spring(dampingRatio = 0.32f, stiffness = 420f))
        }
    }
    BoxWithConstraints(
        modifier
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
            .semantics {
                role = Role.Button
                onClick(label = label) { currentOnPress(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        val badge: Dp = (minOf(maxWidth, maxHeight) * 0.46f).coerceIn(40.dp, 120.dp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            MorphingBadge(signal = signal, size = badge, color = content.copy(alpha = 0.16f)) {
                Icon(painterResource(icon), contentDescription = null, tint = content, modifier = Modifier.size(badge * 0.46f))
            }
            Text(label, style = if (primary) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineLarge, color = content)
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
            "Tap a slide to preview · tap it again to show everyone",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
            itemsIndexed(view.slides, key = { i, _ -> "${view.slidesKey}#$i" }) { i, s ->
                SlideTile(
                    index = i, title = s.title, current = i == view.slide, picked = i == picked,
                    useThumb = view.thumbs, thumbKey = view.slidesKey, thumb = thumb,
                    onClick = { onTap(i) }, modifier = Modifier.width(128.dp).animateItem(),
                )
            }
        }
    }
}

@Composable
private fun SlideTile(
    index: Int,
    title: String,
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
    val scale by animateFloatAsState(if (current || picked || big) 1f else 0.9f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow), label = "scale")
    val borderColor by animateColorAsState(
        when { picked -> colors.tertiary; current -> colors.primary; else -> Color.Transparent }, label = "border",
    )
    val img by produceState<ImageBitmap?>(null, thumbKey, index, useThumb) { value = if (useThumb) thumb(index) else null }
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(if (big) 24.dp else 14.dp))
            .border(BorderStroke(3.dp, borderColor), RoundedCornerShape(if (big) 24.dp else 14.dp))
            .background(if (current) colors.primaryContainer else colors.surfaceContainerHighest)
            .clickable(onClick = onClick),
    ) {
        if (img != null) {
            Image(img!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text(
                title,
                style = if (big) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.labelMedium,
                color = if (current) colors.onPrimaryContainer else colors.onSurface,
                maxLines = if (big) 3 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = if (big) 20.dp else 8.dp),
            )
        }
        Box(
            Modifier.align(Alignment.TopStart).padding(6.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
        ) { Text("${index + 1}", color = Color.White, style = MaterialTheme.typography.labelSmall) }
    }
}

@Composable
private fun PreviewPanel(index: Int, view: RemoteView, thumb: suspend (Int) -> ImageBitmap?, onShow: () -> Unit, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val title = view.slides.getOrNull(index)?.title.orEmpty()
    Card(
        Modifier.fillMaxSize(),
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
    ) {
        Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("PREVIEW · SLIDE ${index + 1} OF ${view.total}", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp), color = colors.tertiary)
            SlideTile(index, title, current = false, picked = true, useThumb = view.thumbs, thumbKey = view.slidesKey, thumb = thumb, onClick = onShow, modifier = Modifier.fillMaxWidth(), big = true)
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onShow, modifier = Modifier.weight(1f).height(56.dp)) { Text("Show everyone", style = MaterialTheme.typography.titleMedium) }
                TextButton(onClick = onCancel) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun Waiting(name: String, color: Color) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        HeroShape(size = 168.dp, color = color, searching = true) {
            Icon(painterResource(R.drawable.ic_laptop), null, Modifier.size(44.dp))
        }
        Spacer(Modifier.height(24.dp))
        Text("Connecting to $name…", style = MaterialTheme.typography.headlineSmall)
    }
}
