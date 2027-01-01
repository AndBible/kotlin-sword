/**
 * Distribution License:
 * JSword is free software; you can redistribute it and/or modify it under
 * the terms of the GNU Lesser General Public License, version 2.1 or later
 * as published by the Free Software Foundation. This program is distributed
 * in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even
 * the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU Lesser General Public License for more details.
 *
 * The License is available on the internet at:
 *      http://www.gnu.org/copyleft/lgpl.html
 * or by writing to:
 *      Free Software Foundation, Inc.
 *      59 Temple Place - Suite 330
 *      Boston, MA 02111-1307, USA
 *
 * © CrossWire Bible Society, 2026
 *
 */
package org.crosswire.jsword.versification

import kotlin.test.Test
import kotlin.test.assertEquals
import org.crosswire.jsword.passage.Verse
import org.crosswire.jsword.versification.system.SystemKJVA
import org.crosswire.jsword.versification.system.Versifications

/**
 * Checks every versification mapping table (`<name>.properties`) for the kinds of error that were found in them
 * (AndBible/and-bible#4471, AndBible/and-bible#4449): verses that do not exist, reversed ranges, ranges of unequal
 * length, mappings that jump backwards inside a book, and KJVA verses that nothing maps to.
 *
 * What is odd on purpose, or is a known gap, is listed by name below. A new entry needs the same scrutiny as a table
 * change: equal lengths alone do not find a rule that points at the wrong chapter.
 */
class VersificationTablesTest {
    private val kjva = Versifications.instance().getVersification(SystemKJVA.V11N_NAME)!!

    private val withTable = listOf(
        "Catholic", "Catholic2", "German", "Leningrad", "Luther", "MT", "NRSV", "NRSVA", "Segond", "Synodal", "SynodalProt", "Vulg",
    )

    /** Verses whose KJVA verse comes before that of the verse in front of them. */
    private val backward = mapOf(
        // Sirach 41-42 are divided differently; Dan 3 continues after the Song of the Three.
        "Catholic" to listOf("Sir.42.1", "Dan.3.91"),
        "Catholic2" to listOf("Sir.42.1", "Dan.3.91"),
        // Rom 14:24-26 is KJV 16:25-27.
        "Synodal" to listOf("Rom.15.1"),
        "SynodalProt" to listOf("Rom.15.1"),
        // Ps 42:6 is probably KJV 43:5, but no Vulgate text was at hand to prove it.
        "Vulg" to listOf("Ps.42.6", "Dan.3.91", "Dan.4.1"),
    )

    /**
     * KJVA verses of a book the versification has that no verse of it maps to. Leningrad and MT: the codex has no KJV
     * Neh 7:68 (horses and mules). The rest are known gaps, not decisions: most are deuterocanonical, and apart from the
     * Psalms the Vulg table has very few rules.
     */
    private val unreached = mapOf(
        "Catholic" to "Bar.6.1 2Cor.13.14",
        "Catholic2" to "Bar.6.1 2Cor.13.14",
        "Leningrad" to "Neh.7.68",
        "Luther" to "Jdt.1.12-16 Jdt.2.19-28 Jdt.4.15 Jdt.6.21 Jdt.7.25-32 Jdt.8.29-36 Jdt.10.22-23 Jdt.11.18-23 Jdt.14.17-19 " +
            "AddEsth.8.1 AddEsth.9.1 AddEsth.10.1-13 AddEsth.11.1-12 AddEsth.12.1-6 AddEsth.13.1-18 AddEsth.14.1-19 " +
            "AddEsth.15.1-16 AddEsth.16.1-24 Wis.19.22 Sir.17.32 Sir.19.28-30 Sir.26.29",
        "MT" to "Neh.7.68",
        "NRSVA" to "Tob.7.17-18 Tob.11.19 Tob.13.18 Sir.20.32 Sir.23.28 Sir.41.23-24",
        "Synodal" to "Lev.14.57 Song.1.1 1Esd.5.71-73 1Esd.8.93-96 Tob.7.18 Tob.11.19 Wis.17.21 Wis.19.22 Sir.17.32 " +
            "Sir.19.29-30 Sir.20.32 Sir.26.28-29 Bar.6.1-73 Acts.19.41 2Cor.11.32",
        "SynodalProt" to "Lev.14.57 Song.1.1 Acts.19.41 2Cor.11.32",
        "Vulg" to "Gen.5.32 Gen.49.33 Gen.50.26 Exod.40.37-38 Lev.26.46 Num.11.35 Num.12.16 Num.29.40 Josh.21.44-45 " +
            "Judg.21.25 1Sam.23.29 1Chr.11.47 1Chr.20.8 Neh.3.32 Neh.12.47 Job.41.26-34 Job.42.17 Eccl.6.12 Song.1.17 " +
            "Jer.37.21 Ezek.2.10 Dan.4.35-37 Hos.13.16 Jonah.1.17 Hag.1.15 Jdt.1.13-16 Jdt.2.19-28 Jdt.7.26-32 " +
            "Jdt.8.35-36 Jdt.10.21-23 Jdt.11.22-23 Jdt.14.19 Wis.17.21 Wis.19.21-22 Sir.17.32 Sir.19.29-30 Sir.26.29 " +
            "Bar.6.73 Matt.17.27 Mark.4.41 Mark.9.50 Acts.7.60 Acts.14.28 Acts.19.41 2Cor.13.14",
    )

    private class Rule(val line: String, val left: List<Verse?>, val kjv: List<Verse?>)

    private fun verse(v11n: Versification, ref: String): Verse? {
        val (osis, chapter, verse) = ref.substringBefore('!').split('.')
        val book = BibleBook.fromOSIS(osis) ?: return null
        val c = chapter.toInt()
        val v = verse.toInt()
        if (!v11n.containsBook(book) || c > v11n.getLastChapter(book) || v > v11n.getLastVerse(book, c)) return null
        return Verse(v11n, book, c, v)
    }

    /** The rules that map verses to verses; `?` (no counterpart) and `!` (flag) rules have no range to check. */
    private fun rules(v11n: Versification): List<Rule> = FileVersificationMapping(v11n).mappings
        .filter { it.value != null && it.key!![0] !in "?!" && it.value!![0] != '?' }
        .map { rule ->
            Rule("${rule.key}=${rule.value}", rule.key!!.split('-').map { verse(v11n, it) }, rule.value!!.split('-').map { verse(kjva, it) })
        }

    private fun eachTable(check: (Versification) -> Unit) = withTable.forEach { check(Versifications.instance().getVersification(it)!!) }

    /** The KJVA ordinals of [verse], empty when it has no counterpart. */
    private fun VersificationToKJVMapper.kjvaOrdinals(verse: Verse): List<Int> =
        map(QualifiedKey(verse)).mapNotNull { it.key }.flatMap { key -> key.iterator().asSequence().map { (it as Verse).ordinal }.toList() }

    private fun versesOf(v11n: Versification) = (0..v11n.maximumOrdinal()).asSequence().map { Verse(v11n, it) }
        .filter { it.verse > 0 && !it.book!!.isIntroduction() }

    private fun BibleBook.isIntroduction() = this == BibleBook.INTRO_BIBLE || this == BibleBook.INTRO_OT || this == BibleBook.INTRO_NT

    @Test
    fun everyVerseOfEveryRuleExists() = eachTable { v11n ->
        assertEquals(emptyList(), rules(v11n).filter { null in it.left || null in it.kjv }.map { it.line }, v11n.name)
    }

    @Test
    fun noRangeIsReversed() = eachTable { v11n ->
        fun reversed(ends: List<Verse?>) = null !in ends && ends.first()!!.ordinal > ends.last()!!.ordinal
        assertEquals(emptyList(), rules(v11n).filter { reversed(it.left) || reversed(it.kjv) }.map { it.line }, v11n.name)
    }

    /** One verse may map to several and several to one; otherwise both sides are equally long, apart from a psalm title (verse 0). */
    @Test
    fun rangesAreEquallyLong() = eachTable { v11n ->
        fun List<Verse?>.ordinals() = first()!!.ordinal..last()!!.ordinal
        fun numbered(v: Versification, ordinals: IntRange) = ordinals.count { Verse(v, it).verse != 0 }
        val unequal = rules(v11n).filter { null !in it.left && null !in it.kjv }.filter {
            val left = it.left.ordinals()
            val kjv = it.kjv.ordinals()
            left.count() > 1 && kjv.count() > 1 && left.count() != kjv.count() && numbered(v11n, left) != numbered(kjva, kjv)
        }
        assertEquals(emptyList(), unequal.map { it.line }, v11n.name)
    }

    @Test
    fun versesKeepTheirOrderInsideABook() = eachTable { v11n ->
        val mapper = VersificationToKJVMapper(v11n, FileVersificationMapping(v11n))
        val found = mutableListOf<String>()
        var previousBook: BibleBook? = null
        var previous = 0
        for (verse in versesOf(v11n)) {
            val ordinals = mapper.kjvaOrdinals(verse)
            if (ordinals.isEmpty()) continue
            if (verse.book == previousBook && ordinals.min() < previous) found += verse.getOsisID()
            previousBook = verse.book
            previous = ordinals.max()
        }
        assertEquals(backward[v11n.name].orEmpty(), found, v11n.name)
    }

    @Test
    fun everyKjvaVerseIsReached() = eachTable { v11n ->
        val mapper = VersificationToKJVMapper(v11n, FileVersificationMapping(v11n))
        val reached = versesOf(v11n).flatMap { mapper.kjvaOrdinals(it) }.toSet()
        val missing = versesOf(kjva).filter { v11n.containsBook(it.book) && it.ordinal !in reached }.toList()
        assertEquals(unreached[v11n.name].orEmpty(), compact(missing), v11n.name)
    }

    /** "Job.41.26-34 Job.42.17": runs of verses in one chapter joined. */
    private fun compact(verses: List<Verse>): String {
        val runs = mutableListOf<MutableList<Verse>>()
        for (verse in verses) {
            val last = runs.lastOrNull()?.last()
            if (last != null && last.ordinal + 1 == verse.ordinal && last.chapter == verse.chapter) runs.last() += verse
            else runs += mutableListOf(verse)
        }
        return runs.joinToString(" ") { it.first().getOsisID() + if (it.size > 1) "-${it.last().verse}" else "" }
    }
}
