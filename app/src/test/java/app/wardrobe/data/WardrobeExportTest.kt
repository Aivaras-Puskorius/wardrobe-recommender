package app.wardrobe.data

import app.wardrobe.domain.model.ClothingItem
import app.wardrobe.domain.model.Garment
import app.wardrobe.domain.model.ItemColor
import app.wardrobe.domain.model.Pattern
import app.wardrobe.domain.model.Rating
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Exporting a wardrobe to one file and importing it, on the same phone or another. */
@RunWith(RobolectricTestRunner::class)
class WardrobeExportTest {

    @get:Rule
    val folder = TemporaryFolder()

    /** A phone with the app: its items, ratings and photos. */
    private inner class Phone(name: String, items: List<ClothingItem> = emptyList()) {
        val filesDir: File = folder.newFolder(name)
        val wardrobe = InMemoryWardrobeRepository(items)
        val ratings = InMemoryRatingRepository { NOW }
        val photos = PhotoStore(filesDir)
        val export = WardrobeExport(wardrobe, ratings, photos, UnconfinedTestDispatcher())

        fun addPhoto(name: String, content: String) = photos.file(name).run { parentFile!!.mkdirs(); writeText(content) }
        suspend fun exported() = ByteArrayOutputStream().also { out -> export.export { out } }.toByteArray()
        suspend fun import(file: ByteArray) = export.import { ByteArrayInputStream(file) }
        suspend fun items() = wardrobe.items.first()
        fun photoNames() = photos.file("x").parentFile!!.list().orEmpty().sorted()
    }

    private val tee = SampleData.items.first { it.id == "black-tee" }
    private val striped = tee.copy(
        id = "striped", name = "Dryžuotas „megztinis“", garment = Garment.SWEATER, color = ItemColor.RED,
        pattern = Pattern.STRIPED, secondColor = ItemColor.BLACK, photo = "aa-1.jpg",
    )
    private val photographed = tee.copy(id = "photographed", photo = "bb-2.jpg")

    /** A phone with a drawn item, two photographed ones, a rating and a Start over. */
    private suspend fun oldPhone() = Phone("old", listOf(tee, striped, photographed)).apply {
        addPhoto("aa-1.jpg", "striped photo")
        addPhoto("aa-1.cutout.webp", "striped cut-out")
        addPhoto("bb-2.jpg", "tee photo")
        addPhoto("cc-3.jpg", "a photo no item uses")
        ratings.rate(setOf("striped", "black-tee"), Rating.LIKED)
        ratings.startTasteOver()
    }

    @Test
    fun anEmptyPhoneGetsEverything() = runTest {
        val old = oldPhone()
        val new = Phone("new")
        assertEquals(ImportResult.Imported(added = 3, alreadyHere = 0), new.import(old.exported()))

        assertEquals(old.items(), new.items())
        assertEquals(old.ratings.ratings.first(), new.ratings.ratings.first())
        assertEquals(NOW, new.ratings.tasteSince.first())
        assertEquals(listOf("aa-1.cutout.webp", "aa-1.jpg", "bb-2.jpg"), new.photoNames())
        assertEquals("striped cut-out", new.photos.file("aa-1.cutout.webp").readText())
    }

    @Test
    fun theExportCountsItsItems() = runTest {
        assertEquals(3, oldPhone().export.export { ByteArrayOutputStream() })
    }

    /** Every value of every enum, so a new type or color can't be left out. */
    @Test
    fun everyValueSurvives() = runTest {
        val items = SampleData.items +
            Garment.entries.map { tee.copy(id = "g-$it", garment = it) } +
            ItemColor.entries.map { tee.copy(id = "c-$it", color = it, secondColor = it) } +
            Pattern.entries.map { tee.copy(id = "p-$it", pattern = it) }
        val new = Phone("new")
        new.import(Phone("old", items).exported())
        assertEquals(items, new.items())
    }

    /** Importing only ever adds: an item edited after the export keeps its edits and its photo. */
    @Test
    fun whatIsOnThePhoneStays() = runTest {
        val file = oldPhone().exported()
        val edited = striped.copy(name = "My favorite")
        val phone = Phone("phone", listOf(edited))
        phone.addPhoto("aa-1.jpg", "newer photo")

        assertEquals(ImportResult.Imported(added = 2, alreadyHere = 1), phone.import(file))
        assertEquals(listOf(edited, tee, photographed), phone.items())
        assertEquals("newer photo", phone.photos.file("aa-1.jpg").readText())

        assertEquals(ImportResult.Imported(added = 0, alreadyHere = 3), phone.import(file))
        assertEquals(3, phone.items().size)
    }

    /** A download that stopped early, at every possible byte: either it is complete, or nothing is added. */
    @Test
    fun anIncompleteFileAddsNothing() = runTest {
        val file = oldPhone().exported()
        val complete = Phone("complete").apply { import(file) }.items()
        for (length in file.indices) {
            val phone = Phone("phone-$length")
            val result = phone.import(file.copyOf(length))
            if (result is ImportResult.Imported) {
                assertEquals("$length of ${file.size} bytes", complete, phone.items())
                assertEquals(listOf("aa-1.cutout.webp", "aa-1.jpg", "bb-2.jpg"), phone.photoNames())
            } else {
                assertEquals("$length of ${file.size} bytes", emptyList<ClothingItem>(), phone.items())
                // A photo is whole or it isn't there under its own name. The next app start clears the rest.
                val whole = phone.photoNames().filter { it == "aa-1.jpg" }
                whole.forEach { assertEquals("striped photo", phone.photos.file(it).readText()) }
            }
        }
    }

    @Test
    fun aMissingPhotoDoesNotStopTheExport() = runTest {
        val new = Phone("new")
        assertEquals(ImportResult.Imported(1, 0), new.import(Phone("old", listOf(striped)).exported()))
        assertEquals(listOf(striped), new.items())
    }

    @Test
    fun otherFilesAreRefused() = runTest {
        val phone = Phone("phone")
        val others = listOf(
            byteArrayOf(), "just text".toByteArray(), zip("holiday.jpg" to "a photo"),
            zip("wardrobe.json" to "not json"), zip("wardrobe.json" to "{}"), zip("wardrobe.json" to """{"format":1,"items":[{}]}"""),
        )
        others.forEach { assertEquals(ImportResult.NotAnExport, phone.import(it)) }
        assertEquals(emptyList<ClothingItem>(), phone.items())
    }

    @Test
    fun aFileFromANewerAppIsRefused() = runTest {
        val file = Phone("old", listOf(tee)).exported()
        val phone = Phone("phone")
        assertEquals(ImportResult.FromNewerApp, phone.import(rewritten(file) { it.replace("\"format\":1", "\"format\":2") }))
        assertEquals(ImportResult.FromNewerApp, phone.import(rewritten(file) { it.replace("T_SHIRT", "SPACE_SUIT") }))
        assertEquals(emptyList<ClothingItem>(), phone.items())
    }

    /** A crafted file can't write outside the photo folder, or add an id that would break outfit keys. */
    @Test
    fun namesThatReachOutsideThePhotoFolderAreRefused() = runTest {
        val file = oldPhone().exported()
        val phone = Phone("phone")
        for (name in listOf("../evil.jpg", "/tmp/evil.jpg", "a/../../evil.jpg", "..", "evil.jpg/")) {
            val escaped = name.replace("/", "\\/")
            assertEquals(name, ImportResult.NotAnExport, phone.import(rewritten(file) { it.replace("aa-1.jpg", escaped) }))
        }
        assertEquals(ImportResult.NotAnExport, phone.import(rewritten(file) { it.replace("\"striped\"", "\"stri+ped\"") }))

        // Entries no item asks for are left in the file, wherever they point.
        phone.import(zip("wardrobe.json" to json(Phone("one", listOf(tee)).exported()), "photos/extra.jpg" to "x", "../evil.jpg" to "x"))
        assertEquals(emptyList<String>(), phone.photoNames())
        assertFalse(folder.root.walk().any { it.name == "evil.jpg" })
    }

    /** The photos are most of the file and already compressed, so it is about as large as they are. */
    @Test
    fun photosAreStoredUnchanged() = runTest {
        val old = oldPhone()
        val photo = ByteArray(100_000) { (it * 31 % 251).toByte() }
        old.photos.file("bb-2.jpg").writeBytes(photo)
        val file = old.exported()
        assertTrue("${file.size}", file.size in 100_000..105_000)
        val new = Phone("new").apply { import(file) }
        assertArrayEquals(photo, new.photos.file("bb-2.jpg").readBytes())
    }

    private fun zip(vararg entries: Pair<String, String>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
            }
        }
    }.toByteArray()

    private fun json(file: ByteArray) = ZipInputStream(ByteArrayInputStream(file)).use { it.nextEntry; it.readBytes().decodeToString() }

    /** The export [file] with its data changed, and without photos. */
    private fun rewritten(file: ByteArray, change: (String) -> String): ByteArray {
        val text = json(file)
        val changed = change(text)
        check(changed != text) { "Nothing changed in $text" }
        return zip("wardrobe.json" to changed)
    }

    private companion object {
        val NOW: Instant = Instant.parse("2026-12-08T18:00:00Z")
    }
}
