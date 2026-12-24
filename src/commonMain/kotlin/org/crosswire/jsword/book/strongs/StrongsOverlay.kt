package org.crosswire.jsword.book.strongs

import fi.sykero.kdom.Content
import fi.sykero.kdom.Document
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

    /** What the add-on stores for [osisId], such as `Gen.1.3` in the target's own versification; null when nothing usable. */
    fun tags(osisId: String): StoredTags?

    /** Whether something could not be read, so that [tags] was null for verses that may have numbers. */
    val readFailed: Boolean get() = false

    /** Another value when the same version of the add-on was installed again. */
    val fileStamp: String get() = ""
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

    /** What an index of [book] records about its numbers, so that it can be told when they are others; null without an add-on. */
    internal fun identityFor(book: Book): String? = overlayFor(book)?.let(::identity)

    private fun identity(overlay: StrongsOverlay) = "${overlay.id}:${overlay.version}"

    /** What an index records instead of [identityFor] when numbers are missing from it because [overlay] is damaged. */
    internal fun damagedIdentity(overlay: StrongsOverlay): String = "${identity(overlay)}:damaged:${overlay.fileStamp}"

    /** Whether an index of [book] that recorded [identity] has the numbers a build now would find. */
    internal fun isCurrent(book: Book, identity: String?): Boolean {
        val overlay = overlayFor(book) ?: return identity == null
        return identity == identity(overlay) || identity == damagedIdentity(overlay)
    }

    /** Tells that many of the verses in one read of a Bible do not fit its add-on. Tests replace it. */
    internal var reportPoorFit: (book: Book, overlay: StrongsOverlay, failed: Int, checked: Int) -> Unit =
        { book, overlay, failed, checked ->
            log.warn("Strong's add-on {} {} does not fit {} of {} verses of {}; they have no numbers", overlay.id, overlay.version, failed, checked, book.initials)
        }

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

/** How the verses of one read fit the add-on. */
internal class StrongsFit {
    var checked = 0
        private set
    var failed = 0
        private set

    fun add(fits: Boolean) {
        checked++
        if (!fits) failed++
    }

    /** More than 5 % failed. A single verse, which is what an index build reads, says nothing. */
    val isPoor: Boolean get() = checked > 1 && failed * 20 > checked
}

/**
 * Wraps the tokens of [content], the OSIS of one verse as its source filter gives it, in `<w>` elements with the
 * numbers of [stored]. Text is never changed, only divided into more nodes.
 *
 * @return false when the check or the tags do not fit the verse, or when it has Strong's numbers already; [content] is
 * then untouched
 */
fun applyStrongs(content: MutableList<Content>, stored: StoredTags): Boolean {
    if (content.any(::hasStrongs)) return false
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

/** Whether the module itself gives a Strong's number in [content], which it can do without declaring the feature. */
private fun hasStrongs(content: Content): Boolean = content is Element &&
    (content.getAttributeValue(OSISUtil.ATTRIBUTE_W_LEMMA)?.contains(OSISUtil.LEMMA_STRONGS, ignoreCase = true) == true ||
        content.content.any(::hasStrongs))

/**
 * Text that [OSISUtil.getCanonicalText] appends without the space it otherwise puts between two text nodes, because
 * the Bible itself has no node border there.
 *
 * @property continues whether this is a later part of the text node that the preceding text comes from
 */
internal class JoinedText(text: String, val continues: Boolean) : Text(text) {
    override fun shallowCopy(): Text = JoinedText(text, continues)
}

/** A `<w>` that [applyStrongs] added, as opposed to the module's own. It has one child, the text of a token. */
private class AddedWord : Element(OSISUtil.OSIS_ELEMENT_W) {
    override fun shallowCopy(): Element = AddedWord()
}

/**
 * [document] as it is without the words [applyStrongs] added, with every divided text node in one piece again. This is
 * a copy, because the OSIS can be shared; a document without such words is returned itself.
 */
internal fun withoutAddedStrongs(document: Document): Document =
    if (document.content.any(::hasAddedWord)) document.clone().also { undivide(it.rootElement) } else document

private fun hasAddedWord(content: Content): Boolean =
    content is AddedWord || (content is Element && content.content.any(::hasAddedWord))

private fun undivide(element: Element) {
    if (element.content.any { it is AddedWord }) {
        val joined = ArrayList<Content>()
        for (child in element.removeContent()) {
            val text = if (child is AddedWord) child.removeContent().single() as Text else child as? Text
            val start = joined.lastOrNull() as? Text
            if (text is JoinedText && text.continues && start != null) start.append(text.text) else joined += text ?: child
        }
        element.addContent(joined)
    }
    element.children.forEach(::undivide)
}

/** The nodes that replace [node]: its [words] (ascending) in `<w>`, and the text around them. */
private fun divide(node: Text, words: List<Pair<StrongsToken, TagEntry>>): List<Content> = buildList {
    var done = 0
    // Text directly in a seg is joined to what precedes it, which a w around it would hide.
    val inSeg = node.parent?.name == OSISUtil.OSIS_ELEMENT_SEG
    fun piece(end: Int): Text {
        val text = node.text.substring(done, end)
        val continues = done > 0
        done = end
        return if (continues || inSeg) JoinedText(text, continues) else Text(text)
    }
    for ((token, entry) in words) {
        if (token.start > done) add(piece(token.start))
        add(wordElement(entry).addContent(piece(token.end)))
    }
    if (done < node.text.length) add(piece(node.text.length))
}

private fun wordElement(entry: TagEntry): Element = AddedWord().apply {
    setAttribute(OSISUtil.ATTRIBUTE_W_LEMMA, entry.numbers.joinToString(" ", transform = ::lemma))
    if (entry.morphs.isNotEmpty()) {
        setAttribute(OSISUtil.ATTRIBUTE_W_MORPH, entry.numbers.zip(entry.morphs).joinToString(" ") { (tagged, morph) ->
            (if (tagged.number[0] == 'H') OSISUtil.MORPH_OSHM else OSISUtil.MORPH_ROBINSONS) + morph
        })
    }
}

/** Only `strong:` is a number of the word for search; the other parts are for display. */
private fun lemma(tagged: TaggedNumber): String = buildList {
    add(OSISUtil.LEMMA_STRONGS + padded(tagged.number))
    tagged.base?.let { add("strong.base:" + padded(it)) }
    if (tagged.unsure) add("strong.unsure:" + padded(tagged.number))
    tagged.alternatives.mapTo(this) { "strong.alt:" + padded(it) }
}.joinToString(" ")

/** Existing modules write a 0 before every Hebrew number and nothing before a Greek one. */
private fun padded(number: String): String = if (number[0] == 'H') "H0" + number.substring(1) else number
