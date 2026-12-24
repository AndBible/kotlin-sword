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
 * @property morphs codes, either empty or one for each of [numbers] in the same order: a Robinson code (`N-NSF`) for a
 * Greek number, the OSHM code of the whole written word (`HC/Vqw3ms`) for a Hebrew one
 */
data class TagEntry(val indexes: List<Int>, val numbers: List<TaggedNumber>, val morphs: List<String>)

/** Reads the `tags` column of a Strong's add-on, format 1. */
object StrongsTags {
    /** More characters than this break the format. The longest verses need some hundreds. */
    const val MAX_LENGTH = 10_000

    // No repeated groups: each repetition takes stack, and an overflow is not an exception that a reader could catch.
    private val index = Regex("0|[1-9][0-9]*")
    private val number = Regex("[HG][1-9][0-9]*")
    private val robinsonPart = Regex("[A-Z0-9]+")
    // The language and the first part of speech, and any later part. Only a verb has a second capital letter (the stem).
    private val oshmPart = Regex("[ACDNPRST][a-z0-9]*|V[A-Za-z][a-z0-9]+")

    /**
     * The entries of [tags] in their written order, or null when any part of it breaks the format. Reading is strict
     * and all or nothing, because a damaged row must not put numbers on wrong words.
     */
    fun parse(tags: String): List<TagEntry>? {
        if (tags.isEmpty()) return emptyList()
        if (tags.length > MAX_LENGTH) return null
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

        // Later slashes belong to the codes of Hebrew words.
        val body = sides[1].split('/', limit = 2)
        val numbers = body[0].split('+').map { parseNumber(it) ?: return null }
        val morphs = body.getOrNull(1)?.split('+').orEmpty()
        if (body.size == 2 && (morphs.size != numbers.size || !numbers.indices.all { fits(numbers[it].number, morphs[it]) })) return null
        return TagEntry(indexes, numbers, morphs)
    }

    /** Whether [morph] is of the kind that belongs to [number]. No code in use is of both kinds. */
    private fun fits(number: String, morph: String): Boolean =
        if (number[0] == 'H') {
            (morph.startsWith('H') || morph.startsWith('A')) && morph.substring(1).split('/').all(oshmPart::matches)
        } else {
            morph.length >= 3 && morph.split('-').all(robinsonPart::matches)
        }

    /** Null also for an index too big for an Int. */
    private fun parseIndex(text: String): Int? = if (index.matches(text)) text.toIntOrNull() else null

    private fun parseNumber(text: String): TaggedNumber? {
        val sides = text.split('?')
        val own = sides[0].split('~')
        val alternatives = sides.getOrNull(1)?.takeIf { it.isNotEmpty() }?.split('|').orEmpty()
        if (sides.size > 2 || own.size > 2 || !(own + alternatives).all(number::matches)) return null
        // Only a Greek number has a number of its dictionary form besides, and a different one.
        if (own.size == 2 && (own.any { it[0] == 'H' } || own[0] == own[1])) return null
        return TaggedNumber(own[0], own.getOrNull(1), unsure = sides.size == 2, alternatives)
    }

    private fun isAscending(values: List<Int>): Boolean = values.zipWithNext().all { (a, b) -> a < b }
}
