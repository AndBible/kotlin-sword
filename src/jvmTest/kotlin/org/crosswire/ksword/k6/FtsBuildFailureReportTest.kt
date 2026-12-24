package org.crosswire.ksword.k6

import okio.Path.Companion.toOkioPath
import org.crosswire.common.util.Reporter
import org.crosswire.common.util.ReporterEvent
import org.crosswire.common.util.ReporterListener
import org.crosswire.jsword.book.Books
import org.crosswire.jsword.book.sword.SwordBookPath
import org.crosswire.jsword.index.IndexStatus
import org.crosswire.jsword.index.fts.FtsIndexManager
import org.crosswire.ksword.fixtures.fixtureRoot
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** A failed index build tells the user which document it was (#4347). */
class FtsBuildFailureReportTest {
    @Test fun theReportedFailureNamesTheDocument() {
        val dir = Files.createTempDirectory("fts-failure").toFile()
        val saved = SwordBookPath.getAugmentPath()
        val reported = ArrayList<Throwable>()
        val listener = object : ReporterListener {
            override fun reportException(ev: ReporterEvent) { reported += ev.exception!! }
            override fun reportMessage(ev: ReporterEvent) {}
        }
        var statusBefore: IndexStatus? = null
        SwordBookPath.setAugmentPath(arrayOf(fixtureRoot() / "space dir" / "ä"))
        try {
            val book = assertNotNull(Books.installed().getBook("K4RawText"))
            statusBefore = book.indexStatus
            Reporter.addReporterListener(listener)
            val manager = FtsIndexManager(dir.resolve("search").toOkioPath(), dir.resolve("lucene").toOkioPath()) { _, _ ->
                throw IllegalStateException("boom")
            }
            manager.scheduleIndexCreation(book)
            assertEquals(IndexStatus.UNDONE, book.indexStatus)
            val message = assertNotNull(reported.single().message)
            assertTrue(book.name in message, message)
            assertTrue("boom" in message, message)
        } finally {
            Reporter.removeReporterListener(listener)
            statusBefore?.let { Books.installed().getBook("K4RawText")!!.indexStatus = it }
            SwordBookPath.setAugmentPath(saved)
            dir.deleteRecursively()
        }
    }
}
