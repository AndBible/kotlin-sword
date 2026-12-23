package org.crosswire.jsword.book.strongs

import fi.sykero.kdom.Content
import fi.sykero.kdom.Element
import fi.sykero.kdom.Text
import okio.ByteString.Companion.encodeUtf8

/** One word of a verse: the UTF-16 range [start] until [end] of the text node it was found in. */
class StrongsToken(val node: Text, val start: Int, val end: Int) {
    val text: String get() = node.text.substring(start, end)
}

/**
 * Tokenizer 1 of the Strong's add-on format. An add-on refers to words by their position in this list, and the
 * pipeline that writes add-ons has its own implementation, so any change here is a new tokenizer version.
 */
object StrongsTokenizer {
    private const val WORD = "[\\p{L}\\p{M}\\p{N}]+"

    /** The joining characters are the two apostrophes, the ASCII hyphen, U+2010 and U+2011. */
    private val token = Regex("$WORD(['\u2019\\-\u2010\u2011]$WORD)*")

    /**
     * The tokens of [content], the OSIS of one verse, in document order. Each text node is tokenized on its own, so a
     * token never crosses an element boundary. Notes, variant readings, figures and non-canonical titles are left out
     * with everything below them.
     */
    fun tokens(content: List<Content>): List<StrongsToken> = buildList { collect(content, this) }

    private fun collect(content: List<Content>, into: MutableList<StrongsToken>) {
        for (item in content) {
            when (item) {
                is Text -> token.findAll(item.text).mapTo(into) { StrongsToken(item, it.range.first, it.range.last + 1) }
                is Element -> if (!isSkipped(item)) collect(item.content, into)
                else -> Unit
            }
        }
    }

    private fun isSkipped(element: Element): Boolean = when (element.name) {
        "note", "rdg", "figure" -> true
        "title" -> element.getAttributeValue("canonical") != "true"
        else -> false
    }
}

/**
 * The check that ties an add-on's tags to the wording they were made for: the first four bytes of the SHA-256 of
 * [tokens] joined with U+001F, as an unsigned 32-bit number.
 */
fun verseCheck(tokens: List<String>): Long {
    val hash = tokens.joinToString("\u001F").encodeUtf8().sha256()
    return (0 until 4).fold(0L) { value, i -> (value shl 8) or (hash[i].toLong() and 0xFF) }
}
