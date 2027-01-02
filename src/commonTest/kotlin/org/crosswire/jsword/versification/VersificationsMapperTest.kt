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
 * © CrossWire Bible Society, 2014 - 2016
 *
 */
package org.crosswire.jsword.versification

import org.crosswire.jsword.versification.*
import org.crosswire.jsword.versification.system.*
import kotlin.test.*
import org.crosswire.common.util.KLocale
import org.crosswire.common.util.MissingResourceException
import okio.IOException

import org.crosswire.jsword.passage.Key
import org.crosswire.jsword.passage.KeyUtil
import org.crosswire.jsword.passage.NoSuchKeyException
import org.crosswire.jsword.passage.NoSuchVerseException
import org.crosswire.jsword.passage.Passage
import org.crosswire.jsword.passage.PassageKeyFactory
import org.crosswire.jsword.passage.Verse
import org.crosswire.jsword.passage.VerseFactory
import org.crosswire.jsword.versification.system.*

/**
 * Tests a simple two step versifications. And the edge cases,
 * of wanting to go to KJV.
 *
 * @see gnu.lgpl.License The GNU Lesser General Public License for details.
 * @author Chris Burrell
 */
class VersificationsMapperTest {
    private var KJVA: Versification = Versifications.instance().getVersification(SystemKJVA.V11N_NAME)!!
    private var CATHOLIC: Versification = Versifications.instance().getVersification(SystemCatholic.V11N_NAME)!!
    private var CATHOLIC2: Versification = Versifications.instance().getVersification(SystemCatholic2.V11N_NAME)!!
    private var SYNODAL: Versification = Versifications.instance().getVersification(SystemSynodal.V11N_NAME)!!

    @Test
    fun testTwoStepVersification(){
        doTest(CATHOLIC2, "1Sam.20.42", SYNODAL, "1Sam.20.43")
        doTest(CATHOLIC2, "Ps.35.1", SYNODAL, "Ps.34.1")
    }

    @Test
    fun testTwoStepVersificationUsesParts(){
        doTest(CATHOLIC, "Tob.7.11", CATHOLIC2, "Tob.7.11")
        doTest(CATHOLIC, "Tob.7.12", CATHOLIC2, "Tob.7.12")
        doTest(CATHOLIC, "Tob.10.14", CATHOLIC2, "Tob.10.14")
        doTest(CATHOLIC, "Dan.3.52", CATHOLIC2, "Dan.3.52")
        doTest(CATHOLIC, "Ps.35.1", CATHOLIC2, "Ps.35.1")
    }

    @Test
    fun testSingleStepToKJV(){
        doTest(CATHOLIC2, "Gen.32.1", KJVA, "Gen.31.55")
        doTest(CATHOLIC2, "Dan.3.60", KJVA, "PrAzar.1.38")
        doTest(CATHOLIC2, "Esth.15.5", KJVA, "AddEsth.15.2")
        doTest(CATHOLIC2, "Dan.3.52", KJVA, "PrAzar.1.29-PrAzar.1.30")
    }

    @Test
    fun testMissingMappings(){
        doTest(CATHOLIC, "Rev.1.1", CATHOLIC2, "Rev.1.1")
    }

    @Test
    fun testSameKey(){
        doTest(CATHOLIC, "Rev.1.1", CATHOLIC, "Rev.1.1")
    }

    @Test
    fun testSingleStepFromKJV(){
        doTest(KJVA, "Gen.31.55", CATHOLIC, "Gen.32.1")
        doTest(KJVA, "AddEsth.13.5", CATHOLIC2, "Esth.13.5")
        doTest(KJVA, "Tob.11.1", CATHOLIC, "Tob.10.14 Tob.11.1")
    }

    @Test
    fun testMapVerseZero(){
        doTest(KJVA, "Gen.1.0", KJVA, "Gen.1.0")
        doTest(KJVA, "Gen.1.0", SYNODAL, "Gen.1.0")
        doTest(KJVA, "Ps.50.0", KJVA, "Ps.50.0")
        doTest(KJVA, "Ps.50.0", CATHOLIC, "Ps.50.1")
        doTest(KJVA, "Ps.50.0", SYNODAL, "Ps.49.1")
        doTest(SYNODAL, "Ps.49.1", KJVA, "Ps.50.0-Ps.50.1")
    }

    /** jsword#161. */
    @Test
    fun testSynodalPsalm12Verse6(){
        for (synodal in listOf(SYNODAL, v11n("SynodalProt"))) {
            doTest(synodal, "Ps.12.6", KJVA, "Ps.13.5-Ps.13.6")
            doTest(KJVA, "Ps.13.5", synodal, "Ps.12.6")
            doTest(KJVA, "Ps.13.6", synodal, "Ps.12.6")
            doTest(KJVA, "Ps.12.6", synodal, "Ps.11.7")
        }
    }

    /** jsword#161. */
    @Test
    fun testCatholicHosea12(){
        for (catholic in listOf(CATHOLIC, CATHOLIC2)) {
            doTest(catholic, "Hos.12.1", KJVA, "Hos.11.12")
            doTestRange(catholic, "Hos.12", 2..15, "Hos.12", 1)
            doTest(KJVA, "Hos.1.1", catholic, "Hos.1.1")
            doTest(KJVA, "Hos.1.9", catholic, "Hos.1.9")
            doTest(KJVA, "Hos.2.1", catholic, "Hos.2.3")
        }
    }

    @Test
    fun testSegondPsalmsAndIsaiah64(){
        val segond = v11n("Segond")
        for (psalm in listOf(22, 54, 68, 69)) {
            doTest(segond, "Ps.$psalm.1", KJVA, "Ps.$psalm.1")
            doTest(segond, "Ps.$psalm.2", KJVA, "Ps.$psalm.1")
            // The title and the first verse; the title of Ps 54 fills two.
            doTest(KJVA, "Ps.$psalm.1", segond, "Ps.$psalm.1-Ps.$psalm.${if (psalm == 54) 3 else 2}")
        }
        doTest(segond, "Ps.22.3", KJVA, "Ps.22.2")
        doTest(KJVA, "Ps.21.1", segond, "Ps.21.1-Ps.21.2")
        doTest(segond, "Isa.63.19", KJVA, "Isa.63.19 Isa.64.1")
        doTestRange(segond, "Isa.64", 1..11, "Isa.64", 2)
        doTest(segond, "Mark.10.52", KJVA, "Mark.10.52")
        doTest(segond, "Mark.11.1", KJVA, "Mark.11.1")
        doTest(KJVA, "Mark.10.52", segond, "Mark.10.52")
    }

    @Test
    fun testGermanPsalmTitlesOfTwoVerses(){
        for (german in listOf(v11n("German"), v11n("Luther"))) {
            for (psalm in listOf(51, 52, 54, 60)) {
                doTest(german, "Ps.$psalm.1", KJVA, "Ps.$psalm.0")
                doTest(german, "Ps.$psalm.2", KJVA, "Ps.$psalm.0")
                doTest(german, "Ps.$psalm.3", KJVA, "Ps.$psalm.1")
                doTest(KJVA, "Ps.$psalm.0", german, "Ps.$psalm.1-Ps.$psalm.2")
                doTest(KJVA, "Ps.$psalm.1", german, "Ps.$psalm.3")
            }
        }
    }

    @Test
    fun testGerman1Samuel21And2Corinthians13(){
        for (german in listOf(v11n("German"), v11n("Luther"))) {
            doTest(german, "1Sam.21.15", KJVA, "1Sam.21.14")
            doTest(german, "1Sam.21.16", KJVA, "1Sam.21.15")
            doTest(KJVA, "1Sam.21.14", german, "1Sam.21.15")
            doTest(KJVA, "1Sam.21.15", german, "1Sam.21.16")
            doTest(german, "2Cor.13.12", KJVA, "2Cor.13.12-2Cor.13.13")
            doTest(german, "2Cor.13.13", KJVA, "2Cor.13.14")
            doTest(KJVA, "2Cor.13.12", german, "2Cor.13.12")
            doTest(KJVA, "2Cor.13.13", german, "2Cor.13.12")
            doTest(KJVA, "2Cor.13.14", german, "2Cor.13.13")
        }
    }

    @Test
    fun testSynodal2Corinthians13(){
        for (synodal in listOf(SYNODAL, v11n("SynodalProt"))) {
            doTest(synodal, "2Cor.13.12", KJVA, "2Cor.13.12-2Cor.13.13")
            doTest(synodal, "2Cor.13.13", KJVA, "2Cor.13.14")
            doTest(KJVA, "2Cor.13.12", synodal, "2Cor.13.12")
            doTest(KJVA, "2Cor.13.13", synodal, "2Cor.13.12")
            doTest(KJVA, "2Cor.13.14", synodal, "2Cor.13.13")
        }
    }

    /** Clementine Vulgate, Douay-Rheims and Crampon: 13:12 is the kiss and the greeting of the saints, 13:13 the blessing. */
    @Test
    fun testCatholicAndVulgate2Corinthians13(){
        for (v11n in listOf(CATHOLIC, CATHOLIC2, v11n("Vulg"))) {
            doTest(v11n, "2Cor.13.11", KJVA, "2Cor.13.11")
            doTest(v11n, "2Cor.13.12", KJVA, "2Cor.13.12-2Cor.13.13")
            doTest(v11n, "2Cor.13.13", KJVA, "2Cor.13.14")
            doTest(KJVA, "2Cor.13.12", v11n, "2Cor.13.12")
            doTest(KJVA, "2Cor.13.13", v11n, "2Cor.13.12")
            doTest(KJVA, "2Cor.13.14", v11n, "2Cor.13.13")
        }
    }

    /** The codex has no KJV Neh 7:68 (horses and mules); its 7:68 is KJV 7:69 (camels and donkeys). */
    @Test
    fun testLeningradNehemiah7(){
        for (hebrew in listOf(v11n("Leningrad"), v11n("MT"))) {
            doTest(hebrew, "Neh.7.67", KJVA, "Neh.7.67")
            doTest(hebrew, "Neh.7.68", KJVA, "Neh.7.69")
            doTest(hebrew, "Neh.7.69", KJVA, "Neh.7.70")
            doTest(KJVA, "Neh.7.69", hebrew, "Neh.7.68")
        }
    }

    @Test
    fun testVulgatePsalms(){
        val vulgate = v11n("Vulg")
        doTest(vulgate, "Ps.3.1", KJVA, "Ps.3.0")
        doTest(vulgate, "Ps.3.9", KJVA, "Ps.3.8")
        doTest(KJVA, "Ps.3.8", vulgate, "Ps.3.9")
        doTest(vulgate, "Ps.4.1", KJVA, "Ps.4.0")
        doTestRange(vulgate, "Ps.4", 2..8, "Ps.4", 1)
        doTest(KJVA, "Ps.4.8", vulgate, "Ps.4.9-Ps.4.10")
        doTest(vulgate, "Ps.28.1", KJVA, "Ps.29.0-Ps.29.1")
        doTest(KJVA, "Ps.29.1", vulgate, "Ps.28.1")
        doTestRange(vulgate, "Ps.98", 1..9, "Ps.99", 1)
        doTest(KJVA, "Ps.98.1", vulgate, "Ps.97.1")
    }

    /** AndBible/and-bible#4483: the rule was a range that began with a part of a verse, and unmapping it threw. */
    @Test
    fun testSynodal1Kings18Verse34(){
        for (synodal in listOf(SYNODAL, v11n("SynodalProt"))) {
            doTest(synodal, "1Kgs.18.34", KJVA, "1Kgs.18.33-1Kgs.18.34")
            doTest(synodal, "1Kgs.18.34", v11n("KJV"), "1Kgs.18.33-1Kgs.18.34")
            doTest(synodal, "1Kgs.18.34", v11n("NRSV"), "1Kgs.18.33-1Kgs.18.34")
            // The Leningrad codex divides the two verses at the same place.
            doTest(synodal, "1Kgs.18.34", v11n("Leningrad"), "1Kgs.18.34")
            doTest(v11n("Leningrad"), "1Kgs.18.33", synodal, "1Kgs.18.33")
            doTest(KJVA, "1Kgs.18.33", synodal, "1Kgs.18.33-1Kgs.18.34")
            doTest(KJVA, "1Kgs.18.34", synodal, "1Kgs.18.34")
        }
    }

    /**
     * Tests that we can resolve an entire passage
     *
     * @throws NoSuchKeyException
     */
    @Test
    fun testPassageResolves(){
        var mapper: VersificationsMapper = VersificationsMapper.instance()
        var k: Key = mapper.map(KeyUtil.getPassage(PassageKeyFactory.instance().getKey(CATHOLIC, "Gen.32")), CATHOLIC2)

        assertEquals("Gen.32", k.getOsisRef())
        assertVersification(CATHOLIC2, k)
    }

    private fun v11n(name: String): Versification = Versifications.instance().getVersification(name)!!

    /** Each verse of [sourceVerses] in chapter [source] maps to one KJVA verse of chapter [target], counted from [firstTarget], and back. */
    private fun doTestRange(sourceV11n: Versification, source: String, sourceVerses: IntRange, target: String, firstTarget: Int){
        for ((i, verse) in sourceVerses.withIndex()) {
            doTest(sourceV11n, "$source.$verse", KJVA, "$target.${firstTarget + i}")
            doTest(KJVA, "$target.${firstTarget + i}", sourceV11n, "$source.$verse")
        }
    }

    /**
     * Executes a test
     *
     * @param source    the source versification
     * @param sourceKey the source key
     * @param target    the target versification
     * @param targetKey the target key
     * @throws NoSuchVerseException an exception if we can't create the source verse key.
     */
    private fun doTest(source: Versification, sourceKey: String, target: Versification, targetKey: String){
        var mapper: VersificationsMapper = VersificationsMapper.instance()
        var k: Key = mapper.mapVerse(VerseFactory.fromString(source, sourceKey), target)

        assertEquals(targetKey, k.getOsisRef())
        assertVersification(target, k)
    }

    private fun assertVersification(catholic2: Versification, k: Key) {
        if (k is Verse) {
            assertEquals(catholic2, k.versification)
        }

        if (k is Passage) {
            assertEquals(catholic2, k.versification)
        }
    }
}
