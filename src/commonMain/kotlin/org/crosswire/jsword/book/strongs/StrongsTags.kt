package org.crosswire.jsword.book.strongs

/**
 * A Strong's number as written in an add-on, such as `G2258` or `H430` (no padding).
 *
 * @property base the number of the dictionary form, when the add-on gives one
 * @property unsure whether the add-on marks [number] uncertain; [alternatives] can be empty even then
 */
data class TaggedNumber(val number: String, val base: String?, val unsure: Boolean, val alternatives: List<String>)

/**
 * The numbers of one or more tokens; every token in [indexes] gets all of [numbers].
 *
 * @property morphs Robinson codes, either empty or one for each of [numbers] in the same order
 */
data class TagEntry(val indexes: List<Int>, val numbers: List<TaggedNumber>, val morphs: List<String>)

/** Reads the `tags` column of a Strong's add-on, format 1. */
object StrongsTags {
    private const val NUMBER = "[HG][1-9][0-9]*"
    private val index = Regex("0|[1-9][0-9]*")
    private val number = Regex("($NUMBER)(?:~($NUMBER))?(\\?((?:$NUMBER(?:\\|$NUMBER)*)?))?")
    private val morph = Regex("[A-Za-z0-9-]+")

    /**
     * The entries of [tags] in their written order, or null when any part of it breaks the format. Reading is strict
     * and all or nothing, because a damaged row must not put numbers on wrong words.
     */
    fun parse(tags: String): List<TagEntry>? {
        if (tags.isEmpty()) return emptyList()
        val entries = tags.split(';').map { parseEntry(it) ?: return null }
        val firstIndexes = entries.map { it.indexes.first() }
        val allIndexes = entries.flatMap { it.indexes }
        return entries.takeIf { isAscending(firstIndexes) && allIndexes.toSet().size == allIndexes.size }
    }

    private fun parseEntry(entry: String): TagEntry? {
        val sides = entry.split('=')
        if (sides.size != 2) return null
        val indexes = sides[0].split(',').map { parseIndex(it) ?: return null }
        if (!isAscending(indexes)) return null

        val body = sides[1].split('/')
        if (body.size > 2) return null
        val numbers = body[0].split('+').map { parseNumber(it) ?: return null }
        val morphs = body.getOrNull(1)?.split('+').orEmpty()
        if (body.size == 2 && (morphs.size != numbers.size || !morphs.all(morph::matches))) return null
        return TagEntry(indexes, numbers, morphs)
    }

    /** Null also for an index too big for an Int. */
    private fun parseIndex(text: String): Int? = if (index.matches(text)) text.toIntOrNull() else null

    private fun parseNumber(text: String): TaggedNumber? {
        val groups = number.matchEntire(text)?.groups ?: return null
        return TaggedNumber(
            number = groups[1]!!.value,
            base = groups[2]?.value,
            unsure = groups[3] != null,
            alternatives = groups[4]?.value?.takeIf { it.isNotEmpty() }?.split('|').orEmpty(),
        )
    }

    private fun isAscending(values: List<Int>): Boolean = values.zipWithNext().all { (a, b) -> a < b }
}
