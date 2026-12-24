package org.crosswire.jsword.book.sword

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.Deflater
import org.crosswire.jsword.book.BookException
import org.crosswire.jsword.passage.DefaultLeafKeyList
import org.crosswire.jsword.passage.Key
import org.crosswire.jsword.passage.NoSuchKeyException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * OSHM, the dictionary of the Open Scriptures Hebrew morphology codes, has its index keys in capitals, but the codes
 * depend on case: `HVqp3ms` (qal) and `HVQp3ms` (qal passive) are both `HVQP3MS` there. Only the `n` of the entry
 * tells the code. The entries here are invented.
 */
class HebrewMorphologyKeysTest {
    private val root: File = Files.createTempDirectory("hebrew-morph").toFile()
    private companion object {
        var modules = 0
    }

    @After fun cleanUp() {
        root.deleteRecursively()
    }

    private fun entry(code: String, text: String) = code.uppercase() to "<entryFree n=\"$code\"> $text</entryFree>"

    private val entries = listOf(
        entry("AC", "aramaic conjunction"),
        entry("HC/VHw3ms", "only the other one"),
        entry("HC/Vqw3ms", "and active"),
        entry("HC/VQw3ms", "and passive"),
        entry("HNp", "name"),
        entry("HVqp3ms", "active"),
        entry("HVQp3ms", "passive"),
    )

    private fun int(value: Int) = ByteArray(4) { (value shr 8 * it).toByte() }

    /** A zLD module like OSHM: the entries are in compressed blocks of two, so a pair can be in two blocks. */
    private fun module(entries: List<Pair<String, String>> = this.entries, feature: String = "HebrewParse"): SwordDictionary {
        val name = "morph${modules++}" // open file states are pooled per book
        val dir = File(root, "modules/lexdict/zld/$name").apply { mkdirs() }
        val idx = ByteArrayOutputStream()
        val dat = ByteArrayOutputStream()
        val zdx = ByteArrayOutputStream()
        val zdt = ByteArrayOutputStream()
        entries.chunked(2).forEachIndexed { block, own ->
            val texts = own.map { it.second.toByteArray() + 0 }
            var offset = 4 + 8 * own.size
            var data = int(own.size)
            for (text in texts) {
                data += int(offset) + int(text.size)
                offset += text.size
            }
            texts.forEach { data += it }
            val deflater = Deflater().apply { setInput(data); finish() }
            val buffer = ByteArray(10_000)
            val packed = buffer.copyOf(deflater.deflate(buffer))
            zdx.write(int(zdt.size()) + int(packed.size))
            zdt.write(packed)
            own.forEachIndexed { i, (key, _) ->
                val record = "$key\r\n".toByteArray() + int(block) + int(i)
                idx.write(int(dat.size()) + int(record.size))
                dat.write(record)
            }
        }
        for ((extension, bytes) in listOf("idx" to idx, "dat" to dat, "zdx" to zdx, "zdt" to zdt)) {
            File(dir, "dict.$extension").writeBytes(bytes.toByteArray())
        }
        val metaData = SwordBookMetaData(
            ("[$name]\nDataPath=./modules/lexdict/zld/$name/dict\nModDrv=zLD\nEncoding=UTF-8\nCompressType=ZIP\n" +
                "SourceType=TEI\nFeature=$feature\n").toByteArray(),
            "$name.conf",
        ).apply { library = root.toURI() }
        return SwordDictionary(metaData, ZLDBackend(metaData))
    }

    private fun textOf(book: SwordDictionary, key: Key) = book.getRawText(key).substringAfter("> ").substringBefore("<")

    @Test fun codesThatDifferOnlyInCaseHaveTheirOwnEntries() {
        val book = module()
        for ((code, text) in listOf(
            "HVqp3ms" to "active", "HVQp3ms" to "passive", "HC/Vqw3ms" to "and active", "HC/VQw3ms" to "and passive", "HNp" to "name",
        )) {
            val key = book.getKey(code)
            assertEquals(code, key.getName())
            assertEquals(text, textOf(book, key))
            // A window stores the reference of the key and makes the key from it again.
            assertEquals(text, textOf(book, book.getKey(key.getOsisRef())))
        }
    }

    @Test fun theOrderOfAPairDoesNotMatter() {
        val book = module(entries.dropLast(2) + entries.takeLast(2).reversed())
        assertEquals("active", textOf(book, book.getKey("HVqp3ms")))
        assertEquals("passive", textOf(book, book.getKey("HVQp3ms")))
    }

    @Test fun aCodeWithoutItsOwnEntryIsNotFound() {
        val book = module()
        for (code in listOf("HC/Vhw3ms", "hNp", "AC/Vqw3ms", "HVqp3mp")) {
            assertThrows(code, NoSuchKeyException::class.java) { book.getKey(code) }
            assertFalse(code, book.contains(DefaultLeafKeyList(code)))
            assertThrows(code, BookException::class.java) { book.getRawText(DefaultLeafKeyList(code)) }
        }
    }

    /** Stored before keys had the exact code. The name of the key tells which code the entry is about. */
    @Test fun theKeyOfTheIndexIsStillFound() {
        assertEquals("HNp", module().getKey("HNP").getName())
        assertTrue(module().getKey("HVQP3MS").getName() in listOf("HVqp3ms", "HVQp3ms"))
    }

    @Test fun everyListedKeyOpensItsOwnEntry() {
        val book = module()
        val keys = book.getGlobalKeyList().toList()
        assertEquals(listOf("AC", "HC/VHw3ms", "HC/Vqw3ms", "HC/VQw3ms", "HNp", "HVqp3ms", "HVQp3ms"), keys.map { it.getName() })
        assertEquals(entries.map { it.second.substringAfter("> ").substringBefore("<") }, keys.map { textOf(book, it) })
        assertEquals(keys.indices.toList(), keys.map { book.getGlobalKeyList().indexOf(it) })
    }

    @Test fun anEntryWithoutItsCodeKeepsTheKeyOfTheIndex() {
        val book = module(listOf("AC" to "<entryFree> x</entryFree>", "HNP" to "<entryFree n=\"other\"> y</entryFree>", "HR" to ""))
        assertEquals(listOf("AC", "HNP", "HR"), book.getGlobalKeyList().map { it.getName() })
        assertEquals("y", textOf(book, book.getKey("HNp")))
    }

    @Test fun otherDictionariesKeepTheirKeys() {
        assertEquals("HVQP3MS", module(feature = "GreekParse").getKey("HVqp3ms").getName())
    }
}
