package org.crosswire.jsword.book.strongs

import fi.sykero.kdom.Content
import fi.sykero.kdom.output.Format
import fi.sykero.kdom.output.XMLOutputter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class StrongsFormatTest {
    private fun tokensOf(osis: String) = StrongsTokenizer.tokens(parseFragment(osis)).map { it.text }

    private val hebrewCheck = 4258354531L

    private fun plain(number: String) = TaggedNumber(number, null, false, emptyList())

    @Test
    fun tokensMatchFixtures() = strongsFixtures.forEach { assertEquals(it.tokens, tokensOf(it.osis), it.name) }

    @Test
    fun checksMatchFixtures() = strongsFixtures.forEach { assertEquals(it.chk, verseCheck(it.tokens), it.name) }

    @Test
    fun fixtureTagsAreValidAndInRange() = strongsFixtures.forEach { fixture ->
        val indexes = assertNotNull(StrongsTags.parse(fixture.tags), fixture.name).flatMap { it.indexes }
        assertTrue(indexes.isNotEmpty(), fixture.name)
        assertTrue(indexes.all { it in fixture.tokens.indices }, fixture.name)
    }

    @Test
    fun expectedOsisOnlyAddsWordElements() = strongsFixtures.forEach {
        assertEquals(it.osis, it.expectedOsis.replace(Regex("</?w\\b[^>]*>"), ""), it.name)
        assertEquals(it.tokens, tokensOf(it.expectedOsis), it.name)
    }

    @Test
    fun offsetsAreUtf16PositionsInTheirOwnTextNode() {
        val content = parseFragment("x\uD800\uDF48y ja <hi>ei, me</hi>")
        val tokens = StrongsTokenizer.tokens(content)
        assertEquals(listOf(0 to 4, 5 to 7, 0 to 2, 4 to 6), tokens.map { it.start to it.end })
        assertSame<Any>(content[0], tokens[1].node)
        assertEquals("ei, me", tokens[3].node.text)
    }

    @Test
    fun aCommentEndsATokenLikeAnElementBoundary() {
        assertEquals(listOf("sun", "flower"), tokensOf("sun<!-- -->flower"))
        assertEquals(listOf("sunflower"), tokensOf("sunflower"))
    }

    @Test
    fun aReferenceIsReadLikeAnyOtherElement() {
        assertEquals(listOf("yksi", "Joh", "3", "kaksi"), tokensOf("yksi <reference osisRef=\"John.3\">Joh 3</reference> kaksi"))
    }

    @Test
    fun everythingBelowASkippedElementIsSkipped() {
        for (open in listOf("note", "rdg", "figure", "title", "title canonical=\"false\"")) {
            val close = open.substringBefore(' ')
            assertEquals(
                listOf("yksi", "kaksi"),
                tokensOf("yksi <$open>a <title canonical=\"true\">b</title> <reference>c <hi>d</hi></reference></$close> kaksi"),
                open,
            )
        }
    }

    @Test
    fun checkIsUnsignedAndDependsOnTokenBorders() {
        assertTrue(strongsFixtures.any { it.chk > Int.MAX_VALUE }, "no fixture has the top bit set")
        // printf '' | sha256sum
        assertEquals(0xe3b0c442L, verseCheck(emptyList()))
        assertTrue(verseCheck(listOf("ab", "c")) != verseCheck(listOf("a", "bc")))
    }

    @Test
    fun parsesSeveralNumbersAndUncertainty() = assertEquals(
        listOf(
            TagEntry(
                listOf(4, 6),
                listOf(TaggedNumber("G2258", "G1510", true, listOf("G2036", "G846")), plain("G3956")),
                listOf("V-IAI-3S", "A-NPN"),
            ),
        ),
        StrongsTags.parse("4,6=G2258~G1510?G2036|G846+G3956/V-IAI-3S+A-NPN"),
    )

    @Test
    fun parsesInterleavedEntries() = assertEquals(
        listOf(
            TagEntry(listOf(3), listOf(plain("H216")), emptyList()),
            TagEntry(listOf(4, 6), listOf(TaggedNumber("H1961", null, true, listOf("H935"))), emptyList()),
            TagEntry(listOf(5), listOf(plain("H216")), emptyList()),
        ),
        StrongsTags.parse("3=H216;4,6=H1961?H935;5=H216"),
    )

    @Test
    fun uncertaintyWithoutAlternatives() = assertEquals(
        listOf(TagEntry(listOf(0), listOf(TaggedNumber("H1", null, true, emptyList()), plain("H2")), emptyList())),
        StrongsTags.parse("0=H1?+H2"),
    )

    @Test
    fun hebrewMorphIsTheCodeOfTheWholeWord() = assertEquals(
        listOf(
            TagEntry(listOf(0), listOf(plain("H559")), listOf("HC/Vqw3ms")),
            TagEntry(
                listOf(1),
                listOf(TaggedNumber("H776", null, true, listOf("H127")), plain("H4430"), plain("G935")),
                listOf("HR/Ncfsa", "AR/Ncmsd/Td", "N-NSM"),
            ),
        ),
        StrongsTags.parse("0=H559/HC/Vqw3ms;1=H776?H127+H4430+G935/HR/Ncfsa+AR/Ncmsd/Td+N-NSM"),
    )

    @Test
    fun largestIndexIsAccepted() =
        assertEquals(listOf(Int.MAX_VALUE), StrongsTags.parse("2147483647=H1")?.single()?.indexes)

    @Test
    fun malformedTagsAreNull() = listOf(
        "x", "1=", "1=Z5", "1=H", "2=H1;1=H2", "1=H1;1=H2", "1=G1+G2/N-NSF", "-1=H1",
        // numbers
        "1=H0", "1=H01", "1=h1", "1=H1a", "1=H\u0661", "1=H1+", "1=+H1", "1=H1~", "1=H1~H02", "1=H1~H2~H3",
        "1=H1~H2", "1=G1~H2", "1=H1~G2", "1=G1~G1", "1=G1~G1?",
        // uncertainty
        "1=H1?|H2", "1=H1?H2|", "1=H1?H2||H3", "1=H1??", "1=H1?H2~H3", "1=H1|H2", "1=H1?H2?",
        // indexes
        "=H1", "H1", "+1=H1", "01=H1", "\u0661=H1", "1,=H1", ",1=H1", "2,1=H1", "1,1=H1", "2147483648=H1",
        "99999999999999999999=H1", "1,3=H1;3=H2", "1,3=H1;2,3=H2",
        // morphs
        "1=G1/", "1=G1/ADV+", "1=G1/ADV+ADV", "1=G1/N_N", "1=G1/ADV/ADV", "1=G1/\u00C4DV", "1=G1/N-", "1=G1/-ADV", "1=G1/adv",
        // the kind of the code is not that of the number
        "1=G1/HNp", "1=G1/HR", "1=G1/HC/Vqw3ms", "1=H1/ADV", "1=H1/HEB", "1=H1/ARAM", "1=H1/N-NSM", "1=H1+G1/N-NSM+HNp",
        "1=H1/", "1=H1/HNp/", "1=H1//HNp", "1=H1/H", "1=H1/H/Np", "1=H1/XNp", "1=H1/hNp", "1=H1/HNP", "1=H1/HV", "1=H1/HVq",
        "1=H1/HNp+", "1=H1+H2/HNp", "1=H1/HNp+HNp", "1=H1/HN-p", "1=H1/HN\u0661",
        // separators
        ";", "1=H1;", ";1=H1", "1=H1;;2=H2", "1=H1=H2", " 1=H1", "1=H1 ", "1=H1\n", "1=H1; 2=H2",
    ).forEach { assertNull(StrongsTags.parse(it), it) }

    /** A regex that repeats a group needs stack for every repetition, and a stack overflow is not an exception. */
    @Test
    fun manyAlternativesNeedNoStack() {
        val alternatives = List(3000) { "H${it % 9 + 1}" }
        val numbers = StrongsTags.parse("0=H1?" + alternatives.joinToString("|"))?.single()?.numbers
        assertEquals(alternatives, numbers?.single()?.alternatives)
        assertNull(StrongsTags.parse("0=H1?" + alternatives.joinToString("|") + "|X"))
    }

    @Test
    fun tagsOverTheLengthLimitAreNull() {
        fun ofLength(length: Int) = "0=H1?" + "H1|".repeat(length / 3 - 3) + "H".padEnd(length - 5 - 3 * (length / 3 - 3), '1')
        assertEquals(StrongsTags.MAX_LENGTH, ofLength(StrongsTags.MAX_LENGTH).length)
        assertNotNull(StrongsTags.parse(ofLength(StrongsTags.MAX_LENGTH)))
        assertNull(StrongsTags.parse(ofLength(StrongsTags.MAX_LENGTH + 1)))
    }

    @Test
    fun aLongJoinedWordNeedsNoStack() {
        val word = List(20_000) { "a" }.joinToString("-")
        assertEquals(listOf("x", word, "y"), tokensOf("x $word- --y"))
    }

    /**
     * Pointed and accented Hebrew: the marks belong to their word, and a maqaf (U+05BE) parts words. The words are
     * escaped, because an editor can reorder the marks, and the check was computed with another SHA-256.
     */
    @Test
    fun hebrewWithPointsAndMaqaf() {
        val words = listOf(
            "\u05DB\u05BC\u05B6\u05AB\u05DC\u05B6\u05D1", "\u05D2\u05BC\u05B8\u05D3\u05D5\u05B9\u05DC", "\u05E8\u05B8\u05E5",
            "\u05D0\u05B6\u05DC", "\u05D4\u05B7\u05D1\u05BC\u05B7\u0594\u05D9\u05B4\u05EA",
        )
        val osis = "${words[0]} ${words[1]} ${words[2]} ${words[3]}\u05BE${words[4]}\u05C3"
        val content = parseFragment(osis) as MutableList<Content>
        assertEquals(words, StrongsTokenizer.tokens(content).map { it.text })
        assertEquals(hebrewCheck, verseCheck(words))
        assertTrue(applyStrongs(content, StoredTags(hebrewCheck, "0=H3611;3=H413;4=H1004")))
        fun w(number: String, word: String) = "<w lemma=\"strong:H0$number\">$word</w>"
        assertEquals(
            "${w("3611", words[0])} ${words[1]} ${words[2]} ${w("413", words[3])}\u05BE${w("1004", words[4])}\u05C3",
            XMLOutputter(Format.getRawFormat()).outputString(content),
        )
    }

    @Test
    fun emptyTagsAreEmpty() = assertEquals(emptyList(), StrongsTags.parse(""))
}
