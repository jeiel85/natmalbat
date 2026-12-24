package com.jeiel85.natmalbat

import com.jeiel85.natmalbat.core.Field
import com.jeiel85.natmalbat.core.Finding
import com.jeiel85.natmalbat.core.THEMES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    /** Every place where [word] can be read in the field, looked for here: from every cell, in each of the eight directions. Each place is the set of its cells. */
    private fun places(f: Field, word: String): Set<Set<Int>> {
        val out = HashSet<Set<Int>>()
        for (y in 0 until f.tall) for (x in 0 until f.wide) for (dy in -1..1) for (dx in -1..1) {
            if (dx == 0 && dy == 0) continue
            val cells = word.indices.map { (x + dx * it) to (y + dy * it) }
            if (cells.all { (a, b) -> a in 0 until f.wide && b in 0 until f.tall } && cells.indices.all { f.letters[cells[it].second * f.wide + cells[it].first] == word[it] }) out += cells.map { (a, b) -> b * f.wide + a }.toSet()
        }
        return out
    }

    @Test fun theWordsOfEverySubjectAreSound() {
        assertTrue(THEMES.size >= 24); assertEquals(THEMES.size, THEMES.map { it.name }.distinct().size)
        for (theme in THEMES) {
            assertTrue(theme.name, theme.words.size >= 20); assertEquals(theme.name, theme.words.size, theme.words.distinct().size)
            for (word in theme.words) {
                assertTrue("${theme.name} $word", word.length in 2..5 && word.all { it in '가'..'힣' })
                // No word is part of another of its subject, read forwards or backwards: a word found is then never the inside of a longer one.
                for (other in theme.words) assertTrue("${theme.name}: $word in $other", word == other || (word !in other && word.reversed() !in other))
            }
        }
    }

    @Test fun fieldsAreLaidOutByTheirNumber() {
        for (n in 1..150) {
            val f = Field(n)
            assertEquals(THEMES[(n - 1) % THEMES.size].name, f.theme.name)
            assertEquals("field $n", if (n <= 2) 5 to 5 else if (n <= 6) 5 to 6 else if (n <= 12) 6 to 6 else if (n <= 24) 6 to 7 else if (n <= 40) 7 to 8 else 7 to 9, f.wide to f.tall)
            assertEquals("field $n", if (n <= 2) 3 else if (n <= 6) 4 else if (n <= 12) 5 else if (n <= 24) 6 else if (n <= 40) 7 else 8, f.words.size)
            assertEquals(f.words.size, f.words.distinct().size); assertTrue(f.words.all { it in f.theme.words }); assertEquals(f.words.size, f.lines.size)
            assertEquals(f.wide * f.tall, f.letters.size)
            // Every syllable of the field is one of the subject's own, so that nothing stands out; the field came out right within a few layings.
            val own = f.theme.words.flatMap { it.toList() }.toSet(); assertTrue("field $n", f.letters.all { it in own }); assertTrue("field $n took ${f.makings} layings", f.makings <= 20)
            for ((w, word) in f.words.withIndex()) {
                val line = f.lines[w]; assertEquals(word, String(CharArray(line.size) { f.letters[line[it]] }))
                // A word runs across, down, slanting down from the seventh field on, slanting up from the twenty-fifth: always left to right or top to bottom.
                val dx = line[1] % f.wide - line[0] % f.wide; val dy = line[1] / f.wide - line[0] / f.wide
                assertTrue("field $n $word runs $dx,$dy", (dx to dy) in listOf(1 to 0, 0 to 1) + (if (n >= 7) listOf(1 to 1) else emptyList()) + (if (n >= 25) listOf(1 to -1) else emptyList()))
                for (i in 1 until line.size) { assertEquals(dx, line[i] % f.wide - line[i - 1] % f.wide); assertEquals(dy, line[i] / f.wide - line[i - 1] / f.wide) }
            }
            assertEquals(String(f.letters), String(Field(n).letters)); assertEquals(f.words, Field(n).words)
        }
        // The same subject comes round again with other words.
        assertTrue(Field(1).words != Field(1 + THEMES.size).words); assertEquals(Field(1).theme.name, Field(1 + THEMES.size).theme.name)
        // Later fields use every way a word can run.
        assertTrue((7..24).any { n -> Field(n).lines.any { it[1] - it[0] == Field(n).wide + 1 } }); assertTrue((25..60).any { n -> Field(n).lines.any { it[1] - it[0] == 1 - Field(n).wide } })
    }

    @Test fun everyWordLiesInItsFieldOnceAndNoOtherWordOfTheSubjectAtAll() {
        for (n in 1..400) {
            val f = Field(n)
            for ((w, word) in f.words.withIndex()) assertEquals("field $n $word", setOf(f.lines[w].toSet()), places(f, word))
            for (word in f.theme.words) if (word !in f.words) assertTrue("field $n has $word, which is not on its list", places(f, word).isEmpty())
        }
    }

    @Test fun aLineThatSpellsAWordFindsItEitherWayRound() {
        val f = Field(30)
        for ((w, word) in f.words.withIndex()) {
            val line = f.lines[w]
            val one = Finding(f); assertEquals(word, w, one.word(line.first(), line.last())); assertEquals(w, one.pick(line.first(), line.last()))
            assertTrue(one.found(w)); assertEquals(f.words.size - 1, one.left); assertEquals("${line.first()}-${line.last()}", one.log)
            // A word already found is not found again.
            assertNull(one.pick(line.first(), line.last())); assertNull(one.pick(line.last(), line.first())); assertEquals(1, one.count)
            val back = Finding(f); assertEquals(w, back.pick(line.last(), line.first())); assertTrue(back.found(w)); assertEquals("${line.last()}-${line.first()}", back.log)
            // A part of a word is no word, and neither is a word with a syllable more.
            val part = Finding(f); if (line.size > 2) assertNull(part.pick(line[0], line[line.size - 2])); assertNull(part.pick(line[1], line.last())); assertEquals(0, part.count)
        }
        val finding = Finding(f)
        // Cells that are no straight line, one cell alone, and cells off the field pick nothing.
        assertNull(f.line(0, f.wide + 2)); assertNull(finding.pick(0, f.wide + 2)); assertNull(f.line(3, 3)); assertNull(finding.pick(3, 3))
        assertNull(finding.pick(-1, 2)); assertNull(finding.pick(0, f.letters.size)); assertEquals(0, finding.count)
        assertEquals(listOf(0, 1, 2, 3), f.line(0, 3)); assertEquals(listOf(3, 2, 1, 0), f.line(3, 0)); assertEquals(listOf(0, f.wide + 1, 2 * f.wide + 2), f.line(0, 2 * f.wide + 2))
        assertEquals(listOf(2 * f.wide, f.wide + 1, 2), f.line(2 * f.wide, 2)); assertEquals(listOf(5, 5 + f.wide), f.line(5, 5 + f.wide))
        // A straight line that spells no word picks nothing.
        val none = (0 until f.letters.size - 1).first { c -> c % f.wide < f.wide - 1 && finding.word(c, c + 1) == null }
        assertNull(finding.pick(none, none + 1)); assertEquals("", finding.log)
    }

    @Test fun theFieldIsDoneWhenEveryWordIsFound() {
        for (n in listOf(1, 9, 26, 44)) {
            val f = Field(n); val finding = Finding(f)
            assertFalse(finding.done); assertEquals(f.words.size, finding.left)
            // Help finds the words in the order of the list.
            for (w in f.words.indices) { assertFalse(finding.done); assertEquals(w, finding.hint()); assertEquals(w, finding.help()); assertTrue(finding.found(w)); assertEquals(f.words.size - w - 1, finding.left) }
            assertTrue(finding.done); assertNull(finding.hint()); assertNull(finding.help()); assertEquals(f.words.indices.toList(), finding.order)
            // Found in another order, help goes on with the first word still missing.
            val other = Finding(f); val last = f.words.size - 1
            assertEquals(last, other.pick(f.lines[last].first(), f.lines[last].last())); assertEquals(0, other.pick(f.lines[0].last(), f.lines[0].first())); assertEquals(1, other.hint())
            assertEquals(listOf(last, 0), other.order)
        }
    }

    @Test fun theLastFindCanBeTakenBack() {
        val f = Field(18); val finding = Finding(f)
        assertFalse(finding.undo())
        finding.pick(f.lines[2].first(), f.lines[2].last()); finding.pick(f.lines[0].last(), f.lines[0].first())
        assertEquals(2, finding.count)
        assertTrue(finding.undo()); assertTrue(finding.found(2)); assertFalse(finding.found(0)); assertEquals("${f.lines[2].first()}-${f.lines[2].last()}", finding.log)
        assertTrue(finding.undo()); assertEquals("", finding.log); assertEquals(f.words.size, finding.left); assertFalse(finding.undo())
        // A field with every word found stays so.
        while (!finding.done) finding.help()
        val log = finding.log; assertFalse(finding.undo()); assertEquals(log, finding.log)
        finding.reset(); assertEquals("", finding.log); assertEquals(f.words.size, finding.left)
    }

    @Test fun whatWasFoundIsWrittenDownAndReadBack() {
        val f = Field(33); val finding = Finding(f)
        finding.pick(f.lines[3].first(), f.lines[3].last()); finding.pick(f.lines[1].last(), f.lines[1].first()); finding.help()
        assertEquals(3, finding.count)
        val again = Finding(f, finding.log)
        assertEquals(finding.log, again.log); assertEquals(f.words.indices.map { finding.found(it) }, f.words.indices.map { again.found(it) }); assertEquals(finding.order, again.order)
        // A log with a pick that could not have been made, or that is not a log at all, is not used.
        val a = f.lines[0].first(); val b = f.lines[0].last()
        for (bad in listOf("$a-$b,$a-$b", "$a-$b,$b-$a", "$a-${a}", "0-${f.letters.size}", "-1-2", "$a", "$a-$b-3", "x-y", "$a;$b", "1.5-2")) { val fresh = Finding(f, bad); assertEquals(bad, "", fresh.log); assertEquals(f.words.size, fresh.left) }
        assertEquals("", Finding(f, "").log); assertEquals("$a-$b", Finding(f, ",$a-$b,,").log)
        // The log of a field with every word found reads back as done.
        while (!finding.done) finding.help()
        assertTrue(Finding(f, finding.log).done); assertNotNull(Finding(f, finding.log).order)
    }
}
