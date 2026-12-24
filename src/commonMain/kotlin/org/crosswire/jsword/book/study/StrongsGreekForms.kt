package org.crosswire.jsword.book.study

import org.crosswire.common.util.KswordResources

/**
 * The embedded table of Greek Strong's numbers that name an inflected form ("was" G2258) with the number of their
 * dictionary form (G1510). See the README of `src/embeddedResources` for its format and origin.
 */
object StrongsGreekForms {
    private const val PATH = "strongs-greek-forms.tsv"

    /** The table as it is in the file: tab-separated form number, base number and Robinson codes, no header. */
    fun tsv(): String = checkNotNull(KswordResources.text(PATH)) { "$PATH is not embedded" }
}
