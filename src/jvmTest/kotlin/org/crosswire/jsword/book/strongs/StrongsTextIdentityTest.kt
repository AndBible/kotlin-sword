package org.crosswire.jsword.book.strongs

import fi.sykero.kdom.Element
import org.crosswire.jsword.book.Book
import org.crosswire.jsword.book.BookData
import org.crosswire.jsword.book.Books
import org.crosswire.jsword.book.FeatureType
import org.crosswire.jsword.book.OSISUtil
import org.crosswire.jsword.book.sword.SwordBookMetaData
import org.crosswire.jsword.index.fts.writtenText
import org.crosswire.jsword.passage.Key
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * An add-on that gives every word of a real Bible a number leaves the text of every verse as it was, as [OSISUtil] and
 * the search index read it. The text that bookmarks, sharing and speech use comes from the SAX handlers in
 * `:sharedLogic`, whose `StrongsAddonTextTest` compares it. Failures name verses only, because the modules are copyrighted.
 */
class StrongsTextIdentityTest {
    @Test fun finStlk2017() = assertTextIsTheSame("FinSTLK2017")

    @Test fun finRk() = assertTextIsTheSame("FinRK")

    /** Tags every token of the verse it is asked for, from what the source filter gives for that verse. */
    private class TagEverything(private val book: Book) : StrongsOverlay {
        override val id = "TagEverything"
        override val version = "1"
        lateinit var verse: Key
        var words = 0

        override fun tags(osisId: String): StoredTags {
            check(osisId == verse.getOsisID()) { "asked for $osisId when reading ${verse.getOsisID()}" }
            val osis = (book.bookMetaData as SwordBookMetaData).filter.toOSIS(book, verse, book.getRawText(verse))
            val tokens = StrongsTokenizer.tokens(osis).map { it.text }
            words = tokens.size
            return StoredTags(verseCheck(tokens), tokens.indices.joinToString(";") { "$it=H1" })
        }
    }

    private fun assertTextIsTheSame(initials: String) {
        val book = Books.installed().getBook(initials)
        assumeTrue("$initials is not in ~/.sword: its text identity was NOT checked", book != null)
        val overlay = TagEverything(book!!)
        val changed = ArrayList<String>()
        var verses = 0
        val saved = StrongsOverlays.provider
        try {
            StrongsOverlays.provider = null
            assertFalse(book.hasFeature(FeatureType.STRONGS_NUMBERS), "$initials has its own numbers")
            for (verse in book.getGlobalKeyList()) {
                StrongsOverlays.provider = null
                val plain = BookData(book, verse).getOsisFragment(false)
                overlay.verse = verse
                overlay.words = 0
                StrongsOverlays.provider = StrongsOverlayProvider { overlay }
                val tagged = BookData(book, verse).getOsisFragment(false)
                if (overlay.words == 0) continue
                verses++
                val same = OSISUtil.getCanonicalText(plain) == OSISUtil.getCanonicalText(tagged) &&
                    writtenText(plain) == writtenText(tagged) &&
                    OSISUtil.getPlainText(plain) == OSISUtil.getPlainText(tagged)
                if (!same || numberedWords(tagged) != overlay.words) changed += verse.getOsisID()
            }
        } finally {
            StrongsOverlays.provider = saved
        }
        println("$initials: $verses verses compared")
        assertTrue(verses > 30_000, "$initials: only $verses verses compared")
        assertTrue(changed.isEmpty(), "$initials: ${changed.size} of $verses verses differ, first ${changed.take(10)}")
    }

    private fun numberedWords(element: Element): Int =
        element.getChildren("w").count { it.getAttributeValue("lemma") == "strong:H01" } +
            element.children.sumOf { numberedWords(it) }
}
