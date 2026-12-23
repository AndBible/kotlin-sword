package org.crosswire.jsword.index.fts

import okio.FileSystem
import okio.Path
import org.crosswire.jsword.book.Book
import org.crosswire.jsword.book.BookData
import org.crosswire.jsword.book.Books
import org.crosswire.jsword.book.strongs.StoredTags
import org.crosswire.jsword.book.strongs.StrongsOverlay
import org.crosswire.jsword.book.strongs.StrongsOverlayProvider
import org.crosswire.jsword.book.strongs.StrongsOverlays
import org.crosswire.jsword.book.sword.SwordBookPath
import org.crosswire.jsword.index.IndexStatus
import org.crosswire.jsword.index.IndexStatusEvent
import org.crosswire.jsword.index.IndexStatusListener
import org.crosswire.ksword.fixtures.fixtureRoot
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** An index is current only for the Strong's add-on it was built with. */
class StrongsIndexIdentityTest {
    private val fs = FileSystem.SYSTEM
    private val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "strongs-identity-${Random.nextLong().toString(16)}"
    private var savedAugmentPath: Array<Path> = emptyArray()
    private var savedProvider: StrongsOverlayProvider? = null
    private var onRead: () -> Unit = {}
    private lateinit var manager: FtsIndexManager
    private val statuses = HashMap<Book, IndexStatus?>()

    @BeforeTest fun install() {
        savedAugmentPath = SwordBookPath.getAugmentPath()
        SwordBookPath.setAugmentPath(arrayOf(fixtureRoot() / "space dir" / "ä"))
        savedProvider = StrongsOverlays.provider
        StrongsOverlays.provider = null
        manager = FtsIndexManager(root / "search", root / "lucene") { b, k -> BookData(b, k).getOsisFragment(false).also { onRead() } }
    }

    @AfterTest fun restore() {
        StrongsOverlays.provider = savedProvider
        manager.closeAllIndexes()
        statuses.forEach { (book, status) -> status?.let { book.indexStatus = it } }
        SwordBookPath.setAugmentPath(savedAugmentPath)
        fs.deleteRecursively(root, mustExist = false)
    }

    private fun book(initials: String): Book =
        assertNotNull(Books.installed().getBook(initials), initials).also { statuses.getOrPut(it) { it.indexStatus } }

    private val target get() = book("K4RawText")

    /** An add-on for [target] only. */
    private fun use(id: String, version: String) {
        val overlay = object : StrongsOverlay {
            override val id = id
            override val version = version
            override fun tags(osisId: String): StoredTags? = null
        }
        StrongsOverlays.provider = StrongsOverlayProvider { if (it.initials == "K4RawText") overlay else null }
    }

    private fun storedIdentity(book: Book) =
        assertNotNull(FtsIndexStore.open(manager.finalPathForTest(book), readOnly = true)).use { it.metadata().strongsOverlay }

    @Test fun anIndexWithoutTheKeyIsCurrentOnlyWithoutAnOverlay() {
        manager.scheduleIndexCreation(target)
        assertNull(storedIdentity(target))
        assertFalse(manager.needsReindexing(target))
        use("Addon", "1.0")
        assertTrue(manager.needsReindexing(target))
        assertEquals(1, manager.revalidateIndexStatuses(listOf(target)))
        assertEquals(IndexStatus.UNDONE, target.indexStatus)
    }

    @Test fun anIndexIsStaleWhenItsOverlayChangesOrGoes() {
        use("Addon", "1.0")
        manager.scheduleIndexCreation(target)
        assertEquals("Addon:1.0", storedIdentity(target))
        assertFalse(manager.needsReindexing(target))
        use("Addon", "1.1")
        assertTrue(manager.needsReindexing(target), "another version")
        use("Other", "1.0")
        assertTrue(manager.needsReindexing(target), "another add-on")
        StrongsOverlays.provider = null
        assertTrue(manager.needsReindexing(target), "removed")
        use("Addon", "1.0")
        assertFalse(manager.needsReindexing(target), "the same one again")
    }

    @Test fun theIndexOfAnotherBookIsUnaffected() {
        val other = book("K4ZLD")
        manager.scheduleIndexCreation(other)
        use("Addon", "1.0")
        assertFalse(manager.needsReindexing(other))
        assertEquals(0, manager.revalidateIndexStatuses(listOf(other)))
    }

    /** Verses already read have the old numbers, also when the same add-on is back before the build ends. */
    @Test fun aBuildDuringWhichTheOverlayChangedDoesNotEndDone() {
        for (backAgain in listOf(false, true)) {
            use("Addon", "1.0")
            var reads = 0
            onRead = {
                when (++reads) {
                    2 -> { use("Addon", "1.1"); assertEquals(0, manager.revalidateIndexStatuses(listOf(target)), "skipped while building") }
                    3 -> if (backAgain) use("Addon", "1.0")
                }
            }
            manager.scheduleIndexCreation(target)
            assertEquals(IndexStatus.UNDONE, target.indexStatus)
            assertFalse(manager.hasUsableIndex(target))
        }
        onRead = {}
        manager.scheduleIndexCreation(target)
        assertEquals(IndexStatus.DONE, target.indexStatus)
    }

    /** The change comes after the last check of the build, while revalidation still skips the book. */
    @Test fun anOverlayThatChangesAsTheBuildEndsResetsTheStatus() {
        use("Addon", "1.0")
        val listener = object : IndexStatusListener {
            override fun statusChanged(ev: IndexStatusEvent?) {
                if (ev?.indexStatus != IndexStatus.DONE) return
                use("Addon", "1.1")
                assertEquals(0, manager.revalidateIndexStatuses(listOf(target)), "skipped while building")
            }
        }
        val book = target
        book.addIndexStatusListener(listener)
        try {
            manager.scheduleIndexCreation(book)
        } finally {
            book.removeIndexStatusListener(listener)
        }
        assertEquals(IndexStatus.UNDONE, book.indexStatus)
    }
}
