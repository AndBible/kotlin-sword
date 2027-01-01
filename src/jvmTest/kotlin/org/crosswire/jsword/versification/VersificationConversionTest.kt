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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.crosswire.jsword.passage.Verse
import org.crosswire.jsword.versification.system.Versifications

/** JVM only: some ten million conversions, and the tables and the code are the same on every platform. */
class VersificationConversionTest {
    /**
     * No verse of any versification makes the conversion to another one throw. A rule is only expanded when a verse of it is
     * converted onwards from the KJVA, so a malformed one stays hidden until somebody opens that verse (#4483).
     */
    @Test
    fun everyVerseConvertsToEveryOtherVersification(){
        val converter = VersificationConverter()
        val all = Versifications.instance().iterator().asSequence().map { Versifications.instance().getVersification(it)!! }.toList()
        assertTrue(all.size >= 18, "versifications: ${all.size}")
        val failures = mutableListOf<String>()
        for (source in all) {
            val verses = (0..source.maximumOrdinal()).map { Verse(source, it) }
            for (target in all) {
                if (target == source) continue
                for (verse in verses) {
                    try {
                        converter.convert(verse, target)
                    } catch (e: Exception) {
                        failures += "${source.name} ${verse.getOsisID()} -> ${target.name}: ${e::class.simpleName}"
                    }
                }
            }
        }
        assertEquals("", failures.take(40).joinToString("\n"), "${failures.size} conversions failed")
    }
}
