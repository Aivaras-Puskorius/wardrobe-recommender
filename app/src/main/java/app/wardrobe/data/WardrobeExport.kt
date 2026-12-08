package app.wardrobe.data

import app.wardrobe.domain.model.ClothingItem
import app.wardrobe.domain.model.ItemColor
import app.wardrobe.domain.model.OutfitRating
import app.wardrobe.domain.model.Season
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

sealed interface ImportResult {
    /** [added] items came in. [alreadyHere] others were on the phone and stayed as they are. */
    data class Imported(val added: Int, val alreadyHere: Int) : ImportResult

    /** The file isn't one that [WardrobeExport] wrote. */
    data object NotAnExport : ImportResult

    /** The file has something this version of the app doesn't know. */
    data object FromNewerApp : ImportResult

    /** The file can't be read to its end. Nothing was added. */
    data object Damaged : ImportResult
}

/**
 * The wardrobe as one file to keep anywhere or move to another phone: a ZIP with the items, ratings and Start over time
 * as JSON, then the photos and cut-outs. The theme and the forecast's place stay behind.
 *
 * Importing only adds. An item or rating that is already here stays as it is, so importing twice, or an old file, never
 * loses anything.
 */
class WardrobeExport(
    private val wardrobe: WardrobeRepository,
    private val ratings: RatingRepository,
    private val photos: PhotoStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    /**
     * Writes everything to the stream that [open] returns, and closes it. Returns how many items that was.
     *
     * @throws IOException if it can't all be written. The stream then has an incomplete file.
     */
    suspend fun export(open: () -> OutputStream): Int = withContext(ioDispatcher) {
        val items = wardrobe.items.first()
        val files = items.mapNotNull { it.photo }.flatMap(photos::filesOf).filter { it.exists() }
        val saved = Saved(items, ratings.ratings.first(), ratings.tasteSince.first(), files.map { it.name }.toSet())
        ZipOutputStream(open().buffered()).use { zip ->
            // Photos are compressed already.
            zip.setLevel(Deflater.NO_COMPRESSION)
            zip.putNextEntry(ZipEntry(DATA))
            zip.write(saved.toJson().toString().toByteArray())
            for (file in files) {
                zip.putNextEntry(ZipEntry(PHOTOS + file.name))
                file.inputStream().use { it.copyTo(zip) }
            }
        }
        items.size
    }

    /**
     * Adds what is missing here from the file that [open] reads. Items come in only after all their photos have, so an
     * incomplete file adds none. It can leave photos behind, which the next app start clears like any unused photo.
     */
    suspend fun import(open: () -> InputStream): ImportResult = withContext(ioDispatcher) {
        try {
            ZipInputStream(open().buffered()).use { import(it) }
        } catch (_: IOException) {
            ImportResult.Damaged
        }
    }

    private suspend fun import(zip: ZipInputStream): ImportResult {
        if (zip.nextEntry?.name != DATA) return ImportResult.NotAnExport
        val text = zip.readBytes().decodeToString()
        val saved = try {
            val json = JSONObject(text)
            if (json.getInt("format") > FORMAT) return ImportResult.FromNewerApp
            json.toSaved()
        } catch (_: JSONException) {
            return ImportResult.NotAnExport
        } catch (_: UnknownValueException) {
            return ImportResult.FromNewerApp
        }

        val here = wardrobe.items.first().map { it.id }.toSet()
        val new = saved.items.filterNot { it.id in here }
        // Only the photos of new items are read, by the names the items give. Those were checked in toSaved.
        val missing = new.mapNotNull { it.photo }.flatMap(photos::filesOf)
            .filter { it.name in saved.files }
            .associateByTo(mutableMapOf()) { PHOTOS + it.name }
        while (true) {
            val entry = zip.nextEntry ?: break
            missing.remove(entry.name)?.let { photos.save(zip, it) }
        }
        // A file cut off between two photos ends like a complete one.
        if (missing.isNotEmpty()) return ImportResult.Damaged
        new.forEach { wardrobe.add(it) }
        ratings.restore(saved.ratings, saved.tasteSince)
        return ImportResult.Imported(added = new.size, alreadyHere = saved.items.size - new.size)
    }

    private companion object {
        /** Goes up when an older app could no longer read the file. A new type or color alone doesn't need that. */
        const val FORMAT = 1
        const val DATA = "wardrobe.json"
        const val PHOTOS = "photos/"

        /** Letters, digits and dashes, as [PhotoStore.newFile] names photos. Nothing that leads to another folder. */
        val PHOTO_NAME = Regex("[A-Za-z0-9-]+\\.jpg")
    }

    /** What the JSON holds. [files] are the photos and cut-outs that follow it. */
    private class Saved(
        val items: List<ClothingItem>,
        val ratings: List<OutfitRating>,
        val tasteSince: Instant?,
        val files: Set<String>,
    ) {
        fun toJson() = JSONObject()
            .put("format", FORMAT)
            .put("items", JSONArray(items.map { it.toJson() }))
            .put("ratings", JSONArray(ratings.map { it.toJson() }))
            .put("tasteSince", tasteSince?.toEpochMilli())
            .put("files", JSONArray(files))
    }

    private fun JSONObject.toSaved() = Saved(
        items = getJSONArray("items").objects().map { it.toItem() }.distinctBy { it.id },
        ratings = getJSONArray("ratings").objects().map { it.toRating() },
        tasteSince = if (isNull("tasteSince")) null else Instant.ofEpochMilli(getLong("tasteSince")),
        files = getJSONArray("files").strings().toSet(),
    )

    private fun JSONObject.toItem(): ClothingItem {
        val id = getString("id")
        val photo = if (isNull("photo")) null else getString("photo")
        // The file could be anyone's: see outfitKey for the id.
        if (id.isEmpty() || "+" in id) throw JSONException("Bad item id $id")
        if (photo != null && !PHOTO_NAME.matches(photo)) throw JSONException("Bad photo name $photo")
        return ClothingItem(
            id = id,
            name = getString("name"),
            garment = enum("garment"),
            color = enum("color"),
            material = enum("material"),
            fit = enum("fit"),
            warmth = enum("warmth"),
            seasons = getJSONArray("seasons").strings().map { known<Season>(it) }.toSet(),
            photo = photo,
            pattern = enum("pattern"),
            secondColor = if (isNull("secondColor")) null else enum<ItemColor>("secondColor"),
        )
    }

    private fun JSONObject.toRating() = OutfitRating(
        itemIds = getJSONArray("items").strings().toSet(),
        rating = enum("rating"),
        ratedAt = Instant.ofEpochMilli(getLong("ratedAt")),
    )
}

/** A value that this version of the app doesn't know, such as a type of clothing added later. */
private class UnknownValueException(value: String) : Exception(value)

private fun ClothingItem.toJson() = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("garment", garment.name)
    .put("color", color.name)
    .put("material", material.name)
    .put("fit", fit.name)
    .put("warmth", warmth.name)
    .put("seasons", JSONArray(seasons.map { it.name }))
    .put("photo", photo)
    .put("pattern", pattern.name)
    .put("secondColor", secondColor?.name)

private fun OutfitRating.toJson() = JSONObject()
    .put("items", JSONArray(itemIds))
    .put("rating", rating.name)
    .put("ratedAt", ratedAt.toEpochMilli())

private fun JSONArray.objects() = List(length(), ::getJSONObject)

private fun JSONArray.strings() = List(length(), ::getString)

private inline fun <reified T : Enum<T>> JSONObject.enum(key: String): T = known(getString(key))

private inline fun <reified T : Enum<T>> known(name: String): T =
    enumValues<T>().firstOrNull { it.name == name } ?: throw UnknownValueException(name)
