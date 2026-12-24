package com.jeiel85.natmalbat.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.natmalbat.core.Field
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.roundToInt

/** The paper a field is written on: what lies around it, the sheet itself, and its ink. */
class Paper(val name: String, ground: Long, sheet: Long, ink: Long) { val ground = Color(ground); val sheet = Color(sheet); val ink = Color(ink) }
val PAPERS = listOf(Paper("볕", 0xFFF6EEDC, 0xFFFFFCF4, 0xFF3F3527), Paper("풀", 0xFFE8F2E1, 0xFFF9FDF5, 0xFF2C4230), Paper("물", 0xFFE4EEF6, 0xFFF7FBFE, 0xFF27384A), Paper("놀", 0xFFFAE8DC, 0xFFFFF8F2, 0xFF4A3024))
val Field.paper get() = PAPERS[(number - 1) % PAPERS.size]
/** The colour a found word is marked with, by its place in the list. */
val HUES = listOf(0xFFF7B7AA, 0xFFF8D685, 0xFFBDE4A8, 0xFFA7DDEA, 0xFFCBBDF2, 0xFFF6B6D8, 0xFFBDE8D3, 0xFFFFCBA4).map { Color(it) }
private fun writing() = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
private val shared = writing()
private val WAYS = listOf(1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to -1)

/** Where the syllables of [field] stand: on a grid of cells [cell] wide whose top left corner is [origin]. */
class Lay private constructor(val field: Field, val cell: Float, private val origin: Offset) {
    /** The grid in the middle of [area], no cell of it wider than [most]. A split screen can leave no room at all; the cells are then small, never of no size. */
    constructor(field: Field, area: Rect, most: Float) : this(field, minOf(area.width / field.wide, area.height / field.tall, most).coerceAtLeast(4f), area)
    private constructor(field: Field, cell: Float, area: Rect) : this(field, cell, Offset(area.center.x - cell * field.wide / 2, area.center.y - cell * field.tall / 2))
    /** This lay on its way to [other], [t] of the way there. */
    fun towards(other: Lay, t: Float) = Lay(field, cell + (other.cell - cell) * t, origin + (other.origin - origin) * t)

    val sheet get() = Rect(origin, Size(cell * field.wide, cell * field.tall))
    fun middle(c: Int) = origin + Offset((c % field.wide + .5f) * cell, (c / field.wide + .5f) * cell)
    /** The cell under [at], if any. */
    fun cellAt(at: Offset): Int? {
        val x = floor((at.x - origin.x) / cell).toInt(); val y = floor((at.y - origin.y) / cell).toInt()
        return if (x in 0 until field.wide && y in 0 until field.tall) y * field.wide + x else null
    }
    /**
     * The cell a stroke from cell [from] ends on when the finger is at [at]: the stroke is straightened to the nearest of the eight directions,
     * as long as the finger is far along it, and never leaves the field. A finger still on the first cell, its corners included, ends there:
     * a tap near a corner of a cell is a tap, not a stroke to the cell beside it.
     */
    fun snap(from: Int, at: Offset): Int {
        val d = at - middle(from); if (cellAt(at) == from || d.getDistance() < cell * .5f) return from
        val (dx, dy) = WAYS[((atan2(d.y, d.x) / (PI / 4)).roundToInt() + 8) % 8]; val slant = dx != 0 && dy != 0
        var steps = ((d.x * dx + d.y * dy) / (if (slant) 2f else 1f) / cell).roundToInt().coerceAtLeast(1)
        val x = from % field.wide; val y = from / field.wide
        while (steps > 0 && (x + dx * steps !in 0 until field.wide || y + dy * steps !in 0 until field.tall)) steps--
        return (y + dy * steps) * field.wide + x + dx * steps
    }
}

/** The sheet the syllables are written on. */
fun DrawScope.sheet(lay: Lay, paper: Paper) {
    val r = lay.sheet.inflate(lay.cell * .12f); val round = CornerRadius(lay.cell * .3f)
    drawRoundRect(paper.ink.copy(alpha = .07f), r.topLeft + Offset(0f, lay.cell * .05f), r.size, round)
    drawRoundRect(paper.sheet, r.topLeft, r.size, round)
}

/** A band over the cells from [from] towards [to], [part] of the way there: the mark of a word found, or of a stroke being made. */
fun DrawScope.band(lay: Lay, from: Int, to: Int, color: Color, part: Float = 1f, breadth: Float = .76f) {
    val a = lay.middle(from); val b = a + (lay.middle(to) - a) * part
    if (a == b) drawCircle(color, lay.cell * breadth / 2, a) else drawLine(color, a, b, lay.cell * breadth, StrokeCap.Round)
}

/** Every syllable of the field, on top of whatever marks it. */
fun DrawScope.letters(lay: Lay, paper: Paper, paint: Paint = shared) {
    paint.textSize = lay.cell * .5f; paint.color = paper.ink.toArgb()
    val down = -(paint.ascent() + paint.descent()) / 2
    drawIntoCanvas { canvas -> for (c in lay.field.letters.indices) { val m = lay.middle(c); canvas.nativeCanvas.drawText(lay.field.letters, c, 1, m.x, m.y + down, paint) } }
}

/** A field with every word found, for the album. */
fun portrait(field: Field, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val lay = Lay(field, Rect(0f, 0f, side.toFloat(), side.toFloat()).deflate(side * .08f), side.toFloat())
        drawRect(field.paper.ground); sheet(lay, field.paper)
        for ((w, line) in field.lines.withIndex()) band(lay, line.first(), line.last(), HUES[w % HUES.size])
        letters(lay, field.paper, writing())
    }
}
