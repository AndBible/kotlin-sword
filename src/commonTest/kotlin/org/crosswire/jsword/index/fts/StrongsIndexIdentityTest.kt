package org.crosswire.jsword.index.fts

import okio.FileSystem
import okio.Path
import org.crosswire.common.progress.JobManager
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
    private fun use(id: String, version: String, file: String = "", damagedAt: String? = null) {
        val overlay = object : StrongsOverlay {
            override val id = id
            override val version = version
            override val fileStamp = file
            override var readFailed = false
            override fun tags(osisId: String): StoredTags? {
                if (osisId == damagedAt) readFailed = true
                return null
            }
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

    /**
     * An index made from a damaged file lacks numbers. It is as good as that file, so it is current while the file stays,
     * also after a restart, and outdated when the same version is installed again.
     */
    @Test fun anIndexFromADamagedFileIsCurrentOnlyForThatFile() {
        val keys = target.getGlobalKeyList().map { it.getOsisID() }
        for (damagedAt in listOf(keys[1], keys.last())) {
            use("Addon", "1.0", file = "first", damagedAt)
            manager.scheduleIndexCreation(target)
            assertEquals(IndexStatus.DONE, target.indexStatus)
            assertFalse(manager.needsReindexing(target))
            use("Addon", "1.0", file = "first") // restarted, the damage is not found yet
            assertFalse(manager.needsReindexing(target))
            use("Addon", "1.0", file = "second")
            assertTrue(manager.needsReindexing(target), "damaged at $damagedAt")
        }
        manager.scheduleIndexCreation(target)
        use("Addon", "1.0", file = "third")
        assertFalse(manager.needsReindexing(target), "a whole file is known by its version alone")
    }

    @Test fun theIndexOfAnotherBookIsUnaffected() {
        val other = book("K4ZLD")
        manager.scheduleIndexCreation(other)
        use("Addon", "1.0")
        assertFalse(manager.needsReindexing(other))
        assertEquals(0, manager.revalidateIndexStatuses(listOf(other)))
    }

    /** The old index is kept, so it is right again once the add-on it lacks is gone. */
    @Test fun anIndexThatFitsAgainIsDoneAgain() {
        manager.scheduleIndexCreation(target)
        use("Addon", "1.0")
        assertEquals(1, manager.revalidateIndexStatuses(listOf(target)))
        assertEquals(0, manager.revalidateIndexStatuses(listOf(target)))
        assertEquals(IndexStatus.UNDONE, target.indexStatus)
        StrongsOverlays.provider = null
        assertEquals(1, manager.revalidateIndexStatuses(listOf(target)))
        assertEquals(IndexStatus.DONE, target.indexStatus)
    }

    @Test fun aRequestedOrDeletedIndexIsNotMarkedDone() {
        manager.scheduleIndexCreation(target)
        // Requested, but the manager has not heard of it yet.
        target.indexStatus = IndexStatus.SCHEDULED
        assertEquals(0, manager.revalidateIndexStatuses(listOf(target)))
        assertEquals(IndexStatus.SCHEDULED, target.indexStatus)
        // The status is UNDONE from a listener's or a user's side while the manager builds.
        manager.scheduleHook = { it.indexStatus = IndexStatus.UNDONE; assertEquals(0, manager.revalidateIndexStatuses(listOf(it)), "being built") }
        manager.scheduleIndexCreation(target)
        manager.deleteIndex(target)
        assertEquals(0, manager.revalidateIndexStatuses(listOf(target)))
        assertEquals(IndexStatus.UNDONE, target.indexStatus)
    }

    /** All statuses [block] gives to [target]. */
    private fun statusesDuring(block: () -> Unit): List<IndexStatus?> {
        val seen = ArrayList<IndexStatus?>()
        val listener = object : IndexStatusListener {
            override fun statusChanged(ev: IndexStatusEvent?) { seen += ev?.indexStatus }
        }
        val book = target
        book.addIndexStatusListener(listener)
        try { block() } finally { book.removeIndexStatusListener(listener) }
        return seen
    }

    /** Verses already read have the old numbers. */
    @Test fun aBuildDuringWhichTheOverlayChangesStartsAgain() {
        val keys = target.getGlobalKeyList().getCardinality()
        for (changeAt in listOf(2, keys)) { // the last one is seen only after the build
            use("Addon", "1.0")
            var reads = 0
            onRead = {
                if (++reads == changeAt) { use("Addon", "1.1"); assertEquals(0, manager.revalidateIndexStatuses(listOf(target)), "skipped while building") }
            }
            val seen = statusesDuring { manager.scheduleIndexCreation(target) }
            assertEquals(listOf<IndexStatus?>(IndexStatus.SCHEDULED, IndexStatus.CREATING, IndexStatus.DONE), seen, "change at $changeAt")
            assertEquals(changeAt + keys, reads, "every verse is read again")
            assertEquals("Addon:1.1", storedIdentity(target))
            assertTrue(manager.hasUsableIndex(target))
            manager.deleteIndex(target)
        }
    }

    /** Only once, so that it ends. The change back to the first add-on counts as well. */
    @Test fun aBuildWhoseOverlayChangesTwiceEndsUndone() {
        use("Addon", "1.0")
        var reads = 0
        onRead = {
            when (++reads) {
                2 -> use("Addon", "1.1")
                4 -> use("Addon", "1.0")
            }
        }
        manager.scheduleIndexCreation(target)
        assertEquals(4, reads)
        assertEquals(IndexStatus.UNDONE, target.indexStatus)
        assertFalse(manager.hasUsableIndex(target))
        onRead = {}
        manager.scheduleIndexCreation(target)
        assertEquals(IndexStatus.DONE, target.indexStatus)
    }

    @Test fun aCancelledBuildDoesNotStartAgain() {
        use("Addon", "1.0")
        var reads = 0
        onRead = {
            if (++reads == 2) {
                use("Addon", "1.1")
                assertNotNull(JobManager.findJob("CREATE_INDEX-K4RawText")).cancel()
            }
        }
        manager.scheduleIndexCreation(target)
        assertEquals(2, reads)
        assertEquals(IndexStatus.UNDONE, target.indexStatus)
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

    /**
     * The add-on's name and version stay the same, but the index lacks what the first file could not give. The new file
     * comes in the middle of the build, or while the last verse is read, where only the replaced add-on knows of the damage.
     */
    @Test fun aDamagedAddonInstalledAgainDuringTheBuildEndsUndone() {
        val keys = target.getGlobalKeyList().map { it.getOsisID() }
        for ((damagedAt, changeAt) in listOf(1 to 3, 2 to 2, keys.size to keys.size)) {
            use("Addon", "1.0", file = "first", damagedAt = keys[damagedAt - 1])
            var reads = 0
            onRead = {
                if (++reads == changeAt) {
                    use("Addon", "1.0", file = "second")
                    assertEquals(0, manager.revalidateIndexStatuses(listOf(target)), "skipped while building")
                }
            }
            manager.scheduleIndexCreation(target)
            assertEquals(IndexStatus.UNDONE, target.indexStatus, "damaged at $damagedAt, installed at $changeAt")
            onRead = {}
            manager.scheduleIndexCreation(target)
            assertEquals(IndexStatus.DONE, target.indexStatus)
            assertEquals("Addon:1.0", storedIdentity(target))
        }
    }
}
