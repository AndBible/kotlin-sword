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
 * © CrossWire Bible Society, 2005 - 2016
 *
 */
package org.crosswire.common.xml

import fi.sykero.kdom.Document
import fi.sykero.kdom.sax.KdomEventProvider
import fi.sykero.kdom.sax.ContentHandler
import fi.sykero.kdom.sax.SAXException
import org.crosswire.jsword.book.strongs.withoutAddedStrongs

/**
 * A SAXEventProvider that provides SAX events from a JDOM Document. Words that a Strong's add-on wrapped are given as the
 * undivided text of the Bible ([withoutAddedStrongs]): a handler makes text of the events, and the text it makes can
 * depend on where a run of characters ends.
 * 
 * @see gnu.lgpl.License The GNU Lesser General Public License for details.
 * @author Joe Walker
 */
open class JDOMSAXEventProvider
/**
 * Simple constructor
 * 
 * @param doc the document
 */
(
    /**
     * The document to work from
     */
    private var doc: Document?
) : SAXEventProvider {
    @Throws(SAXException::class)
    override fun provideSAXEvents(handler: ContentHandler?) {
        val document = doc ?: return
        try {
            KdomEventProvider(withoutAddedStrongs(document)).provideSAXEvents(requireNotNull(handler))
        } catch (e: SAXException) {
            throw SAXException(fi.sykero.kdom.JDOMException("Encountered a SAX exception processing the Document: ", e))
        }
    }
}
