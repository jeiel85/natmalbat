package com.jeiel85.natmalbat.core

import kotlin.random.Random

/**
 * Field [number]: a grid of syllables in which some words of one subject lie, each along a straight line: across, down, and from the seventh field on slanting down,
 * from the twenty-fifth also slanting up. Words are always written forwards, never right to left or bottom to top. Words may share a syllable where they cross.
 * The number seeds everything, so a field is the same for everyone. Every word of the field lies in it just once, however it is read, and no other word of the subject lies in it at all.
 */
class Field(val number: Int) {
    val theme = THEMES[(number - 1) % THEMES.size]
    val wide = if (number <= 6) 5 else if (number <= 24) 6 else 7
    val tall = if (number <= 2) 5 else if (number <= 12) 6 else if (number <= 24) 7 else if (number <= 40) 8 else 9
    /** The words to find, in the order they are listed. */
    val words: List<String>
    /** The syllable on every cell, row by row. */
    val letters: CharArray
    /** For every word the cells it lies on, first syllable first. */
    val lines: List<List<Int>>
    /** How many times the field was laid out before it came out right. */
    val makings: Int

    init {
        val count = if (number <= 2) 3 else if (number <= 6) 4 else if (number <= 12) 5 else if (number <= 24) 6 else if (number <= 40) 7 else 8
        // The ways a word can run: a step across and a step down for every syllable.
        val ways = listOf(1 to 0, 0 to 1) + (if (number >= 7) listOf(1 to 1) else emptyList()) + (if (number >= 25) listOf(1 to -1) else emptyList())
        var made: Triple<List<String>, CharArray, List<List<Int>>>? = null; var turn = 0
        while (made == null) made = make(Random(number * 7919L + 137 + turn++ * 41L), count, ways, turn > 40)
        words = made.first; letters = made.second; lines = made.third; makings = turn
    }

    /** One try at a field; null when a word found no room, or the syllables between the words could not be chosen so that every word lies there once only. */
    private fun make(random: Random, count: Int, ways: List<Pair<Int, Int>>, plain: Boolean): Triple<List<String>, CharArray, List<List<Int>>>? {
        val chosen = theme.words.shuffled(random).take(count); val grid = CharArray(wide * tall) { EMPTY }; val lines = HashMap<String, List<Int>>()
        // Long words first: they have the fewest places to go.
        for (word in chosen.sortedByDescending { it.length }) {
            var cells: List<Int>? = null; var tries = 0
            while (cells == null && tries++ < 300) {
                val (dx, dy) = ways[random.nextInt(ways.size)]; val x = random.nextInt(wide); val y = random.nextInt(tall)
                val ex = x + dx * (word.length - 1); val ey = y + dy * (word.length - 1)
                if (ex !in 0 until wide || ey !in 0 until tall) continue
                val line = word.indices.map { (y + dy * it) * wide + x + dx * it }
                if (line.indices.all { grid[line[it]] == EMPTY || grid[line[it]] == word[it] }) cells = line
            }
            if (cells == null) return null
            for (i in word.indices) grid[cells[i]] = word[i]
            lines[word] = cells
        }
        // Between the words: syllables of the subject's own words, so that nothing stands out, or after many tries syllables of no word at all.
        val pool = if (plain) PLAIN.toList() else theme.words.flatMap { it.toList() }
        val letters = CharArray(grid.size) { if (grid[it] == EMPTY) pool[random.nextInt(pool.size)] else grid[it] }
        val own = chosen.associateWith { w -> lines.getValue(w).let { if (it.first() < it.last()) it else it.reversed() } }
        // Where a word of the subject can be read by chance, one of its syllables that belongs to no laid word is drawn again, until no such place is left.
        repeat(150) {
            val stray = theme.words.firstNotNullOfOrNull { w -> found(letters, w).firstOrNull { it != own[w] } } ?: return Triple(chosen, letters, chosen.map { lines.getValue(it) })
            val free = stray.filter { grid[it] == EMPTY }; if (free.isEmpty()) return null
            letters[free[random.nextInt(free.size)]] = pool[random.nextInt(pool.size)]
        }
        return null
    }

    /** Every place where [word] can be read in [letters] along a straight line in any of the eight directions, each as its cells in order from the smaller end. */
    private fun found(letters: CharArray, word: String): Set<List<Int>> {
        val out = HashSet<List<Int>>(); val last = word.length - 1
        for (c in letters.indices) {
            if (letters[c] != word[0]) continue
            for ((dx, dy) in AROUND) {
                if (c % wide + dx * last !in 0 until wide || c / wide + dy * last !in 0 until tall) continue
                val step = dy * wide + dx
                if ((1..last).all { letters[c + step * it] == word[it] }) out += if (step > 0) (0..last).map { c + step * it } else (last downTo 0).map { c + step * it }
            }
        }
        return out
    }

    /** The cells from [from] to [to] if they lie on one straight line, across, down or slanting; null otherwise, or for one cell alone. */
    fun line(from: Int, to: Int): List<Int>? {
        if (from !in letters.indices || to !in letters.indices || from == to) return null
        val dx = to % wide - from % wide; val dy = to / wide - from / wide
        if (dx != 0 && dy != 0 && kotlin.math.abs(dx) != kotlin.math.abs(dy)) return null
        val steps = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)); val step = Integer.signum(dy) * wide + Integer.signum(dx)
        return (0..steps).map { from + step * it }
    }

    private companion object {
        const val EMPTY = ' '
        val AROUND = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, -1 to -1, 1 to -1, -1 to 1)
        const val PLAIN = "갸냐댜랴먀뱌샤쟈챠캬탸퍄햐겨녀뎌려며벼셔져쳐켜텨펴혀"
    }
}
