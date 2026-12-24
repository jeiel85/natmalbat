package com.jeiel85.natmalbat.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.natmalbat.core.Finding
import com.jeiel85.natmalbat.core.Field
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("field", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val finding = remember(number) { Finding(Field(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) PAPERS[0] else finding.field.paper
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (finding.done) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(finding, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("field", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("낱말은 찾는 사람 눈에만 보여요.", "천천히 훑으면 다 나와요.", "숨은 말도 결국 제자리에 있어요.", "한 글자씩 따라가면 돼요.", "오늘도 말 몇 개를 건졌어요.")

private class Mote(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float, val hue: Int)

@Composable
private fun Play(finding: Finding, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val field = finding.field; val paper = field.paper; val count = field.words.size
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(finding.done) }
    // What is drawn runs a little behind what has happened: how far the band of every found word has been drawn yet.
    val grown = remember { FloatArray(count) { if (finding.found(it)) 1f else 0f } }
    val motes = remember { ArrayList<Mote>() }
    // The stroke being made (its first and last cell), the cell chosen by a tap that waits for a second one, and the line that last spelled no word.
    var from by remember { mutableIntStateOf(-1) }
    var to by remember { mutableIntStateOf(-1) }
    var chosen by remember { mutableIntStateOf(-1) }
    var missed by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var fade by remember { mutableFloatStateOf(1f) }
    // How tall the panel of a finished field is, and how far the field has moved up out of its way.
    var panel by remember { mutableIntStateOf(0) }
    var rise by remember { mutableFloatStateOf(if (finding.done) 1f else 0f) }
    // How tall the list of words and the bar of tools under it really are: large type makes them taller than reckoned.
    var foot by remember { mutableIntStateOf(0) }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        // The bars stand beside the field only where the window is wide enough for a column of them; a window a little wider than tall keeps them above and below.
        val wide = w > h && w >= 500 * px; val bar = 60 * px; val gap = 16 * px
        val side = if (wide) maxOf(.42f, 300 * px / w).coerceAtMost(.62f) else 1f
        // The words to find are listed three to a row, above the bar of tools; two to a row where the window is too narrow for three.
        val per = if (w * side < 280 * px) 2 else 3
        val rows = (count + per - 1) / per; val below = maxOf(bar + rows * 40 * px + 8 * px, foot.toFloat())
        val area = if (wide) Rect(gap, gap, w * (1f - side), h - gap) else Rect(gap, bar + 8 * px, w - gap, h - below - 16 * px)
        val lay = remember(w, h, foot) { Lay(field, area, 64 * px) }
        // The words of the list are not written larger than a third above their size, so that five syllables still fit a third of the width.
        val small = LocalDensity.current.fontScale.let { 15f * minOf(it, 1.3f) / it }
        // Where the finished field stands: above the panel, where the panel would lie over it and leaves room enough.
        val above = remember(w, h, panel, foot) { if (!wide && panel > 0 && h - panel - bar - 16 * px >= area.height * .45f) Lay(field, Rect(gap, bar + 8 * px, w - gap, h - panel - 12 * px), 64 * px) else null }

        /** Picks the cells from [a] to [b]: a word not yet found is found; anything else is shown as a miss. */
        fun pick(a: Int, b: Int): Boolean {
            // The last band is still being drawn: a pick then is no miss.
            if (finding.done) return false
            val word = finding.pick(a, b)
            version++
            if (word == null) { missed = if (field.line(a, b) != null) a to b else null; fade = 0f; sound.tok(.1f); return false }
            grown[word] = 0f; missed = null
            sound.place(finding.count); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            save(finding.log)
            return true
        }
        /** A tap on [cell]: the first tap chooses a cell, the second picks the line from it to the cell tapped (the same cell lets it go). */
        fun touch(cell: Int) {
            if (finding.done) return
            if (chosen < 0) { chosen = cell; version++; sound.tok(.06f) } else { val first = chosen; chosen = -1; version++; if (first != cell) pick(first, cell) }
        }

        LaunchedEffect(w, h) {
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t
                var drawing = false
                for (i in grown.indices) { val goal = if (finding.found(i)) 1f else 0f; if (grown[i] != goal) { drawing = true; grown[i] = if (grown[i] < goal) minOf(1f, grown[i] + dt / .22f) else 0f } }
                if (fade < 1f) fade = (fade + dt / .45f).coerceAtMost(1f)
                // The field is drawn anew only while something on it moves.
                if (drawing || finished || motes.isNotEmpty() || fade < 1f) time += dt
                if (!finished && finding.done && !drawing) { finished = true; from = -1; chosen = -1; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                if (finished && rise < 1f) rise = (rise + dt / .6f).coerceAtMost(1f)
                motes.removeAll { f -> f.at += f.speed * dt; f.life -= dt * .14f; f.life <= 0 }
                if (finished && motes.size < 24 && Random.nextFloat() < dt * 5) motes += Mote(Offset(Random.nextFloat() * w, -8 * px + Random.nextFloat() * h * .4f), Offset((Random.nextFloat() - .5f) * 22 * px, (18 + Random.nextFloat() * 26) * px), 1f, (2.5f + Random.nextFloat() * 2.5f) * px, Random.nextFloat() * 6f, Random.nextInt(HUES.size))
            }
        }

        val found = if (version >= 0) count - finding.left else 0
        val saying = if (finished) "${field.number}번째 낱말밭의 낱말을 모두 찾았어요" else "${field.number}번째 낱말밭, 주제 ${field.theme.name}, 낱말 ${count}개 가운데 ${found}개를 찾았어요"
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = saying }.pointerInput(lay) {
            awaitEachGesture {
                val down = awaitFirstDown(); if (finished || finding.done) return@awaitEachGesture
                val first = lay.cellAt(down.position) ?: return@awaitEachGesture
                down.consume(); var taken = false; from = first; to = first; version++
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // A touch that the system takes away comes as a lift already used up: nothing is picked for that.
                    if (!change.pressed && change.isConsumed) taken = true
                    val end = lay.snap(first, change.position)
                    if (end != to) { to = end; version++; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    change.consume()
                    if (!change.pressed) break
                }
                val last = to; from = -1; to = -1; version++
                if (taken) return@awaitEachGesture
                // A stroke over several cells picks them; a tap on one cell chooses it, for a second tap to pick the line.
                if (last != first) { chosen = -1; pick(first, last) } else touch(first)
            }
        }) {
            time; version
            val seen = if (above != null && rise > 0f) lay.towards(above, rise * rise * (3 - 2 * rise)) else lay
            sheet(seen, paper)
            for (i in 0 until count) if (grown[i] > 0f) band(seen, field.lines[i].first(), field.lines[i].last(), HUES[i % HUES.size].copy(alpha = if (finished) .85f + .15f * sin(time * 1.8f + i) else 1f), grown[i] * grown[i] * (3 - 2 * grown[i]))
            missed?.let { (a, b) -> if (fade < 1f) band(seen, a, b, Color(0xFFE57373).copy(alpha = .4f * (1f - fade))) }
            if (from >= 0) band(seen, from, to, paper.ink.copy(alpha = .16f))
            if (chosen >= 0) band(seen, chosen, chosen, paper.ink.copy(alpha = .2f))
            letters(seen, paper)
            for (f in motes) { val a = (f.life * 3).coerceAtMost(1f); drawCircle(HUES[f.hue].copy(alpha = .9f * a), f.size * (.8f + .2f * sin(time * 3f + f.beat)), f.at + Offset(sin(time * 1.2f + f.beat) * 6 * px, 0f)) }
        }
        // The field as a screen reader meets it: every syllable by its row and column. Two of them, chosen one after the other, pick the line between them.
        if (version >= 0 && !finished) {
            val spot = lay.cell * .8f
            for (c in field.letters.indices) {
                val words = "${c / field.wide + 1}행 ${c % field.wide + 1}열 ${field.letters[c]}" + if (c == chosen) ", 고름" else ""
                Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((lay.middle(c).x - spot / 2).roundToInt(), (lay.middle(c).y - spot / 2).roundToInt()) }.size((spot / px).dp).semantics {
                    contentDescription = words
                    onClick("고르기") { touch(c); true }
                })
            }
        }
        Row(Modifier.align(Alignment.TopEnd).fillMaxWidth(side).height(60.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${field.number}번째 낱말밭", fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = paper.ink, maxLines = 1, softWrap = false)
                Text("${found}/${count} · ${field.theme.name}", color = paper.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", paper.ink, setSound)
            Tool(Icons.Outlined.GridView, "찾은 낱말밭 보기", paper.ink, album)
        }
        // The list of words and the bar of tools stand in one column: where large type makes them taller, they grow upwards together.
        if (!finished) Column(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).fillMaxWidth(side).onSizeChanged { if (!wide) foot = it.height }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                for (row in 0 until rows) Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (i in row * per until row * per + per) {
                        if (i >= count) { Spacer(Modifier.weight(1f)); continue }
                        val got = version >= 0 && finding.found(i); val words = field.words[i] + if (got) ", 찾음" else ", 아직"
                        Box(Modifier.weight(1f).padding(3.dp).clip(RoundedCornerShape(14.dp)).background(if (got) HUES[i % HUES.size] else paper.sheet).padding(vertical = 7.dp).semantics { contentDescription = words }, contentAlignment = Alignment.Center) {
                            Text(field.words[i], color = if (got) paper.ink.copy(alpha = .6f) else paper.ink, fontSize = small.sp, lineHeight = (small * 1.34f).sp, maxLines = 1, softWrap = false, textDecoration = if (got) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (field.number == 1) "글자를 따라 그어 낱말을 찾아요. 가로와 세로로 숨어 있어요" else if (field.number == 2) "첫 글자와 끝 글자를 차례로 눌러도 돼요" else if (field.number == 7) "이제 비스듬히 내려가는 낱말도 있어요" else if (field.number == 25) "비스듬히 올라가는 낱말도 있어요" else "",
                    Modifier.weight(1f).padding(start = 4.dp), color = paper.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Tool(Icons.AutoMirrored.Outlined.Undo, "하나 되돌리기", paper.ink) { if (finding.undo()) { chosen = -1; missed = null; version++; save(finding.log); sound.tok(.18f) } }
                Tool(Icons.Outlined.Lightbulb, "낱말 하나 찾아 주기", paper.ink) {
                    if (!finding.done) finding.help()?.let { word -> grown[word] = 0f; chosen = -1; missed = null; version++; sound.place(finding.count); save(finding.log) }
                }
            }
        }
        // The panel stays under the top bar, so the sound and album buttons can still be pressed; a window too low for both gives the panel all of its height.
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).padding(top = if (h / px >= 320) 60.dp else 0.dp).fillMaxWidth(side), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.onSizeChanged { panel = it.height }.verticalScroll(rememberScrollState()).background(paper.ground.copy(alpha = .94f)).padding(24.dp)) {
                Text("낱말 ${count}개를\n모두 찾았어요", color = paper.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text("이번 낱말밭은 '${field.theme.name}'이었어요. " + WORDS[field.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = paper.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(paper.ink, paper.ground)) { Text("다음 낱말밭으로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}
@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Paper, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 다 찾은 낱말밭이\n없어요" else "다 찾은 낱말밭\n${done}곳", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Field, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Field(i).let { it to portrait(it) } } }
            val light = card?.first?.paper ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 낱말밭" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text("${i}번째 · ${light.name}", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Paper) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
