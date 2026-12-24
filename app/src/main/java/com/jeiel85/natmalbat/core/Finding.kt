package com.jeiel85.natmalbat.core

/** One field being searched: the lines picked so far that were words. [log] is an earlier [Finding.log]. */
class Finding(val field: Field, log: String = "") {
    private val found = BooleanArray(field.words.size)
    private val picks = ArrayList<Pair<Int, Int>>()

    init {
        // A log is used only when every pick in it could have been made.
        val old = log.split(",").filter { it.isNotEmpty() }
        if (!old.all { p -> p.split("-").let { it.size == 2 && it[0].toIntOrNull() != null && it[1].toIntOrNull() != null && pick(it[0].toInt(), it[1].toInt()) != null } }) reset()
    }

    fun reset() { found.fill(false); picks.clear() }

    /** Whether word [word] of the list has been found. */
    fun found(word: Int) = found[word]
    val log get() = picks.joinToString(",") { "${it.first}-${it.second}" }
    /** How many words have been found. */
    val count get() = picks.size
    /** How many words are still to be found. */
    val left get() = found.count { !it }
    val done get() = left == 0
    /** The words found, in the order they were found. */
    val order get() = picks.map { (from, to) -> word(from, to)!! }

    /** The word, by its place in the list, that the cells from [from] to [to] spell, read either way; null when they are no line or spell none. */
    fun word(from: Int, to: Int): Int? {
        val cells = field.line(from, to) ?: return null
        val read = String(CharArray(cells.size) { field.letters[cells[it]] })
        return field.words.indexOf(read).takeIf { it >= 0 } ?: field.words.indexOf(read.reversed()).takeIf { it >= 0 }
    }

    /** Picks the cells from [from] to [to]: if they spell a word not yet found it is found, and its place in the list is given. Null otherwise. */
    fun pick(from: Int, to: Int): Int? {
        val word = word(from, to) ?: return null
        if (found[word]) return null
        found[word] = true; picks += from to to
        return word
    }

    /** Takes the last find back; false when there is none, or everything is found. */
    fun undo(): Boolean {
        if (picks.isEmpty() || done) return false
        val keep = picks.dropLast(1); reset()
        for ((from, to) in keep) pick(from, to)
        return true
    }

    /** A word still to be found: the first of the list. Null when all are found. */
    fun hint(): Int? = found.indices.firstOrNull { !found[it] }

    /** Finds the word [hint] names, and gives its place in the list. */
    fun help(): Int? = hint()?.also { pick(field.lines[it].first(), field.lines[it].last()) }
}
