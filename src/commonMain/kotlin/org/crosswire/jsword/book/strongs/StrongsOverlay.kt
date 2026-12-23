package org.crosswire.jsword.book.strongs

import fi.sykero.kdom.Content
import fi.sykero.kdom.Element
import fi.sykero.kdom.Text
import kotlinx.coroutines.CancellationException
import org.crosswire.common.util.Logger
import org.crosswire.common.util.LoggerFactory
import org.crosswire.jsword.book.Book
import org.crosswire.jsword.book.FeatureType
import org.crosswire.jsword.book.OSISUtil
import kotlin.concurrent.Volatile

/** The Strong's numbers an add-on gives to another Bible. Read from several threads at the same time. */
interface StrongsOverlay {
    /** Initials of the add-on. */
    val id: String
    val version: String

    /** What the add-on stores for [osisId], such as `Gen.1.3` in the target's own versification; null when nothing. */
    fun tags(osisId: String): StoredTags?
}

/** One row of an add-on: [tags] are valid only for a verse whose [verseCheck] is [chk]. */
data class StoredTags(val chk: Long, val tags: String)

/**
 * Finds the add-on of a book. Called for every read of every Bible without numbers of its own, so the answer must be
 * quick, and it must not ask [Book.hasFeature], which asks here. A catalogue entry of a repository is a [Book] too; the
 * provider answers null for it.
 */
fun interface StrongsOverlayProvider {
    fun overlayFor(book: Book): StrongsOverlay?
}

/** Where the application registers its Strong's add-ons. */
object StrongsOverlays {
    private val log: Logger = LoggerFactory.getLogger(StrongsOverlays::class)

    @Volatile
    var provider: StrongsOverlayProvider? = null

    /** The overlay to use for [book], null when the module has its own Strong's numbers or the provider fails. */
    fun overlayFor(book: Book): StrongsOverlay? {
        val current = provider ?: return null
        if (book.bookMetaData.hasFeature(FeatureType.STRONGS_NUMBERS)) return null
        return try {
            current.overlayFor(book)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.error("Looking for a Strong's add-on for {} failed", book.initials, e)
            null
        }
    }
}

/**
 * Wraps the tokens of [content], the OSIS of one verse as its source filter gives it, in `<w>` elements with the
 * numbers of [stored]. Text is never changed, only divided into more nodes.
 *
 * @return false when the check or the tags do not fit the verse; [content] is then untouched
 */
fun applyStrongs(content: MutableList<Content>, stored: StoredTags): Boolean {
    val tokens = StrongsTokenizer.tokens(content)
    if (verseCheck(tokens.map { it.text }) != stored.chk) return false
    val entries = StrongsTags.parse(stored.tags) ?: return false
    if (entries.any { it.indexes.last() >= tokens.size }) return false

    val tagged = entries.flatMap { entry -> entry.indexes.map { tokens[it] to entry } }.sortedBy { (token, _) -> token.start }
    // Every replacement is built before the first one is put in place, so a failure cannot leave a half-tagged verse.
    val replacements = tagged.groupBy { (token, _) -> token.node }.map { (node, words) -> node to divide(node, words) }
    for ((node, pieces) in replacements) {
        // A source filter returns top-level nodes without a parent.
        val top = content.indexOf(node)
        val siblings = if (top >= 0) content else node.parent!!.content
        val at = if (top >= 0) top else siblings.indexOf(node)
        siblings.removeAt(at)
        siblings.addAll(at, pieces)
    }
    return true
}

/**
 * Text that [OSISUtil.getCanonicalText] appends without the space it otherwise puts between two text nodes, because
 * the Bible itself has no node border there.
 */
internal class JoinedText(text: String) : Text(text) {
    override fun shallowCopy(): Text = JoinedText(text)
}

/** The nodes that replace [node]: its [words] (ascending) in `<w>`, and the text around them. */
private fun divide(node: Text, words: List<Pair<StrongsToken, TagEntry>>): List<Content> = buildList {
    var done = 0
    // Text directly in a seg is joined to what precedes it, which a w around it would hide.
    val inSeg = node.parent?.name == OSISUtil.OSIS_ELEMENT_SEG
    fun piece(end: Int): Text {
        val text = node.text.substring(done, end)
        val joined = done > 0 || inSeg
        done = end
        return if (joined) JoinedText(text) else Text(text)
    }
    for ((token, entry) in words) {
        if (token.start > done) add(piece(token.start))
        add(wordElement(entry).addContent(piece(token.end)))
    }
    if (done < node.text.length) add(piece(node.text.length))
}

private fun wordElement(entry: TagEntry): Element = OSISUtil.factory().createW().apply {
    setAttribute(OSISUtil.ATTRIBUTE_W_LEMMA, entry.numbers.joinToString(" ", transform = ::lemma))
    if (entry.morphs.isNotEmpty()) {
        setAttribute(OSISUtil.ATTRIBUTE_W_MORPH, entry.morphs.joinToString(" ") { "robinson:$it" })
    }
}

/** Only `strong:` is a number of the word for search; the other parts are for display. */
private fun lemma(tagged: TaggedNumber): String = buildList {
    add("strong:" + padded(tagged.number))
    tagged.base?.let { add("strong.base:" + padded(it)) }
    if (tagged.unsure) add("strong.unsure:" + padded(tagged.number))
    tagged.alternatives.mapTo(this) { "strong.alt:" + padded(it) }
}.joinToString(" ")

/** Existing modules write a 0 before every Hebrew number and nothing before a Greek one. */
private fun padded(number: String): String = if (number[0] == 'H') "H0" + number.substring(1) else number
