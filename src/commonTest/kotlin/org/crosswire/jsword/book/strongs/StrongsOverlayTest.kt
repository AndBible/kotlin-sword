package org.crosswire.jsword.book.strongs

import fi.sykero.kdom.Content
import fi.sykero.kdom.Document
import fi.sykero.kdom.Element
import fi.sykero.kdom.Text
import fi.sykero.kdom.output.Format
import fi.sykero.kdom.output.XMLOutputter
import fi.sykero.kdom.sax.Attributes
import fi.sykero.kdom.sax.DefaultHandler
import kotlinx.coroutines.CancellationException
import okio.FileSystem
import okio.Path
import org.crosswire.common.xml.JDOMSAXEventProvider
import org.crosswire.common.xml.SAXEventProvider
import org.crosswire.jsword.book.Book
import org.crosswire.jsword.book.BookData
import org.crosswire.jsword.book.BookMetaData
import org.crosswire.jsword.book.Books
import org.crosswire.jsword.book.FeatureType
import org.crosswire.jsword.book.OSISUtil
import org.crosswire.jsword.book.sword.SwordBookPath
import org.crosswire.jsword.index.IndexStatus
import org.crosswire.jsword.index.fts.FtsIndexManager
import org.crosswire.jsword.index.fts.writtenText
import org.crosswire.ksword.fixtures.fixtureRoot
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Inserting the numbers of a Strong's add-on, alone and through the generated fixture modules (JVM and iOS). */
class StrongsOverlayTest {
    private var savedAugmentPath: Array<Path> = emptyArray()

    @BeforeTest fun install() {
        savedAugmentPath = SwordBookPath.getAugmentPath()
        SwordBookPath.setAugmentPath(arrayOf(fixtureRoot() / "space dir" / "ä"))
    }

    @AfterTest fun restore() {
        SwordBookPath.setAugmentPath(savedAugmentPath)
    }

    /** Gen.1.1-3 and John.1.1-3, without Strong's numbers of its own. */
    private fun book(): Book = assertNotNull(Books.installed().getBook("K4RawText"))

    private fun <T> withProvider(provider: StrongsOverlayProvider?, block: () -> T): T {
        val saved = StrongsOverlays.provider
        StrongsOverlays.provider = provider
        try {
            return block()
        } finally {
            StrongsOverlays.provider = saved
        }
    }

    private fun overlay(tagsOf: (String) -> StoredTags?) = object : StrongsOverlay {
        override val id = "TestStrongs"
        override val version = "1.0"
        override fun tags(osisId: String) = tagsOf(osisId)
    }

    private fun serialize(content: List<Content>) = XMLOutputter(Format.getRawFormat()).outputString(content)

    private fun read(book: Book, key: String): Element = BookData(book, book.getKey(key)).getOsisFragment(false)

    /** The verse Gen.1.3 of the fixture module: "And God said, Let there be light: and there was light." */
    private val genesisOneThree = overlay { osisId ->
        if (osisId == "Gen.1.3") StoredTags(verseCheck(LIGHT), "1=H430;2=H559;6=H216?H217;9=G2258~G1510") else null
    }

    @Test fun wrapsTokensAsInFixtures() = strongsFixtures.forEach {
        // The parser and the serializer are the same on both sides, so entities and quotes are written alike.
        val expected = serialize(parseFragment(it.expectedOsis))
        val live = parseFragment(it.osis) as MutableList<Content>
        assertTrue(applyStrongs(live, StoredTags(it.chk, it.tags)), it.name)
        assertEquals(expected, serialize(live), it.name)

        // What a source filter returns: the top-level nodes have no parent.
        val parent = parseFragment(it.osis).first().parent!!
        val detached = parent.removeContent()
        assertTrue(applyStrongs(detached, StoredTags(it.chk, it.tags)), it.name)
        assertEquals(expected, serialize(detached), it.name)
    }

    @Test fun wrongCheckLeavesContentUntouched() = strongsFixtures.forEach {
        assertUntouched(it.name, it.osis, StoredTags(it.chk xor 1, it.tags))
    }

    @Test fun indexOutOfRangeLeavesContentUntouched() = strongsFixtures.forEach {
        assertUntouched(it.name, it.osis, StoredTags(it.chk, "99=H1"))
        assertUntouched(it.name, it.osis, StoredTags(it.chk, "0=H1;${it.tokens.size}=H1"))
        assertUntouched(it.name, it.osis, StoredTags(it.chk, "0,${it.tokens.size}=H1"))
    }

    @Test fun malformedTagsLeaveContentUntouched() = strongsFixtures.forEach {
        assertUntouched(it.name, it.osis, StoredTags(it.chk, "0=H1;1=X"))
    }

    /** Some modules have numbers without saying so in their conf; a second set would nest `<w>` elements. */
    @Test fun aVerseWithNumbersOfItsOwnIsUntouched() {
        val osis = "Kissa <hi><w lemma=\"lemma.TR:x strong:G2532\">ja</w></hi> koira"
        val chk = verseCheck(listOf("Kissa", "ja", "koira"))
        assertUntouched("own numbers", osis, StoredTags(chk, "0=H1"))
        val withoutNumbers = parseFragment(osis.replace("strong:G2532", "lemma:y")) as MutableList<Content>
        assertTrue(applyStrongs(withoutNumbers, StoredTags(chk, "0=H1")))
    }

    private fun assertUntouched(name: String, osis: String, stored: StoredTags) {
        val content = parseFragment(osis) as MutableList<Content>
        val nodes = content.toList()
        val before = serialize(content)
        assertFalse(applyStrongs(content, stored), name)
        assertEquals(before, serialize(content), name)
        assertEquals(nodes, content.toList(), name)
    }

    /** [OSISUtil.getCanonicalText] parts text nodes with a space, which must not happen inside a former text node. */
    @Test fun canonicalTextIsTheSame() {
        val extra = listOf("a-b- c <seg>d, e</seg>f <seg>g</seg>h", "(a) b—c…d <q>e</q>,<hi>f</hi>g", "a  b,c")
        for (osis in strongsFixtures.map { it.osis } + extra) {
            val plain = OSISUtil.factory().createDiv().addContent(verse(osis))
            val tagged = OSISUtil.factory().createDiv().addContent(verse(osis))
            val words = (tagged.getContent(0) as Element).content
            val tokens = StrongsTokenizer.tokens(words).map { it.text }
            assertTrue(applyStrongs(words, StoredTags(verseCheck(tokens), tokens.indices.joinToString(";") { "$it=H1" })), osis)
            assertEquals(OSISUtil.getCanonicalText(plain), OSISUtil.getCanonicalText(tagged))
            assertEquals(OSISUtil.getCanonicalText(plain), OSISUtil.getCanonicalText(tagged.clone()))
            assertEquals(writtenText(plain), writtenText(tagged))
            assertEquals(OSISUtil.getPlainText(plain), OSISUtil.getPlainText(tagged))
        }
    }

    private fun verse(osis: String): Element {
        val verse = OSISUtil.factory().createVerse()
        verse.addContent(parseFragment(osis).first().parent!!.removeContent())
        return verse
    }

    /** Every callback a text extractor gets; `characters` is recorded for each call, because extractors depend on it. */
    private fun events(provider: SAXEventProvider): List<String> = buildList {
        provider.provideSAXEvents(object : DefaultHandler() {
            override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
                add("<$qName " + (0 until attributes.length).joinToString { attributes.getQName(it) + "=" + attributes.getValue(it) })
            }
            override fun endElement(uri: String, localName: String, qName: String) { add("</$qName") }
            override fun characters(ch: CharArray, start: Int, length: Int) { add("'" + ch.concatToString(start, start + length)) }
        })
    }

    /** Text extractors treat whitespace at the borders of a text run specially, so they must see the runs of the Bible. */
    @Test fun saxEventsAreThoseOfTheUndividedText() {
        val extra = listOf(
            "a\nb\tc\u2009d  e ", " a", "a<seg>b c</seg>d <seg>e</seg>", "a b<!-- c -->d e", "a<![CDATA[b c]]>d",
            "a <w lemma=\"lemma:x\">b c</w> d", "a <note>b c</note>, d <divineName>e f</divineName>",
        )
        for (osis in strongsFixtures.map { it.osis } + extra) {
            val plain = verse(osis)
            for (step in 1..2) {
                val tagged = verse(osis)
                tagEveryToken(tagged, step)
                assertSameEvents(plain, tagged)
            }
        }
    }

    @Test fun saxEventsKeepAdjoiningTextNodesApart() {
        fun seg() = OSISUtil.factory().createSeg().addContent(Text("a b")).addContent(Text("c d")).addContent(Text("")).addContent(Text("e"))
        val tagged = OSISUtil.factory().createVerse().addContent(seg())
        tagEveryToken(tagged, 1)
        assertSameEvents(OSISUtil.factory().createVerse().addContent(seg()), tagged)
    }

    private fun tagEveryToken(verse: Element, step: Int) {
        val tokens = StrongsTokenizer.tokens(verse.content).map { it.text }
        val tags = tokens.indices.step(step).joinToString(";") { "$it=H1" }
        assertTrue(applyStrongs(verse.content, StoredTags(verseCheck(tokens), tags)))
    }

    private fun assertSameEvents(plain: Element, tagged: Element) {
        val expected = events(JDOMSAXEventProvider(Document(plain.clone())))
        val document = Document(tagged)
        val before = serialize(listOf(tagged))
        assertEquals(expected, events(JDOMSAXEventProvider(document)))
        assertEquals(before, serialize(listOf(document.rootElement)), "the document must not change")
        assertEquals(expected, events(JDOMSAXEventProvider(document.clone())))
    }

    @Test fun bookDataGivesTheEventsOfTheUndividedText() {
        fun data() = BookData(book(), book().getKey("Gen 1:1-3"))
        val expected = events(data().getSAXEventProvider())
        withProvider({ genesisOneThree }) {
            val data = data()
            assertEquals(expected, events(data.getSAXEventProvider()))
            assertEquals(4, data.osisFragment.getChildren("verse")[2].getChildren("w").size)
        }
    }

    @Test fun readingAVerseGivesItsNumbers() {
        val plain = read(book(), "Gen 1:1-3")
        val tagged = withProvider({ genesisOneThree }) { read(book(), "Gen 1:1-3") }
        val verses = tagged.getChildren("verse")
        assertEquals(listOf("Gen.1.1", "Gen.1.2", "Gen.1.3"), verses.map { it.getAttributeValue("osisID") })
        assertEquals(serialize(plain.getChildren("verse").take(2)), serialize(verses.take(2)))
        assertEquals(
            listOf(
                "God" to "strong:H0430", "said" to "strong:H0559",
                "light" to "strong:H0216 strong.unsure:H0216 strong.alt:H0217",
                "was" to "strong:G2258 strong.base:G1510",
            ),
            verses[2].getChildren("w").map { it.text to it.getAttributeValue("lemma") },
        )
        assertEquals(OSISUtil.getCanonicalText(plain), OSISUtil.getCanonicalText(tagged))
    }

    @Test fun ownNumbersWin() {
        val plain = book()
        val tagged = object : Book by plain {
            override var bookMetaData: BookMetaData = object : BookMetaData by plain.bookMetaData {
                override fun hasFeature(feature: FeatureType?) = feature == FeatureType.STRONGS_NUMBERS
            }
        }
        withProvider({ genesisOneThree }) {
            assertSame(genesisOneThree, StrongsOverlays.overlayFor(plain))
            assertNull(StrongsOverlays.overlayFor(tagged))
        }
    }

    @Test fun bookReportsFeatureOnlyWithOverlay() {
        val book = book()
        withProvider(null) { assertFalse(book.hasFeature(FeatureType.STRONGS_NUMBERS)) }
        withProvider({ null }) { assertFalse(book.hasFeature(FeatureType.STRONGS_NUMBERS)) }
        withProvider({ genesisOneThree }) {
            assertTrue(book.hasFeature(FeatureType.STRONGS_NUMBERS))
            assertFalse(book.hasFeature(FeatureType.MORPHOLOGY))
            assertFalse(book.bookMetaData.hasFeature(FeatureType.STRONGS_NUMBERS))
        }
        assertFalse(book.hasFeature(FeatureType.STRONGS_NUMBERS))
    }

    @Test fun bookWithoutOverlayAsksProviderOncePerRead() {
        val book = book()
        val chapter = book.getKey("Gen 1:1-31")
        assertEquals(31, chapter.getCardinality())
        for (overlay in listOf(null, genesisOneThree)) {
            var calls = 0
            withProvider({ calls++; overlay }) { book.getOsisIterator(chapter, true, false).forEach { _ -> } }
            assertEquals(1, calls)
        }
    }

    @Test fun aFailingOverlayDoesNotStopReading() {
        val plain = serialize(listOf(read(book(), "Gen 1:1-3")))
        var asked = 0
        val broken = overlay { asked++; throw IllegalStateException("damaged add-on") }
        assertEquals(plain, withProvider({ broken }) { serialize(listOf(read(book(), "Gen 1:1-3"))) })
        assertEquals(1, asked, "a failed overlay is not asked again during the same read")
        val brokenProvider = StrongsOverlayProvider { throw IllegalStateException("damaged add-on") }
        withProvider(brokenProvider) {
            assertEquals(plain, serialize(listOf(read(book(), "Gen 1:1-3"))))
            assertFalse(book().hasFeature(FeatureType.STRONGS_NUMBERS))
        }
    }

    /** An update of the Bible can leave an add-on behind; one line in the log is enough to see it. */
    @Test fun aChapterThatFitsPoorlyIsReportedOncePerBook() {
        val reports = ArrayList<String>()
        val saved = StrongsOverlays.reportPoorFit
        StrongsOverlays.reportPoorFit = { book, overlay, failed, checked -> reports += "${book.initials} ${overlay.id} $failed/$checked" }
        try {
            val book = book()
            fun read(key: String, overlay: StrongsOverlay) =
                withProvider({ overlay }) { book.getOsisIterator(book.getKey(key), true, false).forEach { _ -> } }
            read("Gen 1:1-3", genesisOneThree)
            assertEquals(emptyList(), reports, "every check fits")
            val wrong = overlay { if (it == "Gen.1.2") null else StoredTags(-1, "0=H1") }
            for (verse in 1..3) read("Gen 1:$verse", wrong)
            assertEquals(emptyList(), reports, "single verses, as an index build reads them")
            repeat(2) { read("Gen 1:1-3", wrong) }
            assertEquals(listOf("K4RawText TestStrongs 2/2"), reports)
        } finally {
            StrongsOverlays.reportPoorFit = saved
        }
    }

    @Test fun moreThanFivePercentOfAReadIsAPoorFit() {
        fun poor(failed: Int, checked: Int) = StrongsFit().apply { repeat(checked) { add(it >= failed) } }.isPoor
        assertFalse(poor(1, 20))
        assertTrue(poor(2, 20))
        assertTrue(poor(1, 19))
        assertFalse(poor(1, 1))
        assertFalse(poor(0, 0))
    }

    @Test fun cancellationIsNotSwallowed() {
        val cancelled = overlay { throw CancellationException("cancelled") }
        withProvider({ cancelled }) { assertFailsWith<CancellationException> { read(book(), "Gen 1:1") } }
        withProvider({ throw CancellationException("cancelled") }) {
            assertFailsWith<CancellationException> { StrongsOverlays.overlayFor(book()) }
        }
    }

    /** Only the primary number is searchable, uncertain or not; the text stays searchable as before. */
    @Test fun indexOfABookWithOnlyAnOverlayHasTheNumbers() {
        val fs = FileSystem.SYSTEM
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "strongs-overlay-${Random.nextLong().toString(16)}"
        val book = book()
        val status: IndexStatus? = book.indexStatus
        val manager = FtsIndexManager(root / "search", root / "lucene") { b, k -> BookData(b, k).getOsisFragment(false) }
        try {
            withProvider({ genesisOneThree }) { manager.scheduleIndexCreation(book) }
            fun find(query: String) = manager.getIndex(book).find(query).map { it.getOsisRef() }
            for (number in listOf("H430", "H0216", "G2258")) assertEquals(listOf("Gen.1.3"), find("strong:$number"), number)
            for (number in listOf("H217", "G1510", "H1")) assertEquals(emptyList(), find("strong:$number"), number)
            assertEquals(listOf("Gen.1.3"), find("\"said let there\""))
        } finally {
            manager.closeAllIndexes()
            status?.let { book.indexStatus = it }
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    private companion object {
        val LIGHT = "And God said Let there be light and there was light".split(' ')
    }
}
