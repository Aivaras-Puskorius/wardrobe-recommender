package app.wardrobe.data

import app.wardrobe.domain.model.ItemColor
import app.wardrobe.domain.model.Lab
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The app color that best matches the item in a photo of one item on a plain background.
 *
 * The photo's border is taken as the background. Pixels in the middle that stand out from it are the item,
 * and each votes for its nearest app color. The color with the most votes wins. When nothing in the middle
 * stands out, as with a white shirt on a white sheet, all the middle pixels vote.
 *
 * INFO(limit): each app color is a single swatch, so in-between shades go to a neighbor, such as dark jeans
 * to navy or burgundy to red. Give each color several swatches if that matters.
 *
 * @param pixels ARGB pixels, row by row, [width] by [height].
 */
fun dominantColor(pixels: IntArray, width: Int, height: Int): ItemColor? {
    if (width == 0 || height == 0) return null
    require(pixels.size == width * height) { "Expected ${width * height} pixels, got ${pixels.size}" }
    val labs = Array(pixels.size) { Lab.of(pixels[it].toLong()) }
    fun at(x: Int, y: Int) = labs[y * width + x]

    val edgeX = maxOf(1, width / 10)
    val edgeY = maxOf(1, height / 10)
    val border = buildList {
        for (y in 0 until height) for (x in 0 until width) {
            if (x < edgeX || x >= width - edgeX || y < edgeY || y >= height - edgeY) add(at(x, y))
        }
    }
    val background = Lab(border.map { it.l }.average(), border.map { it.a }.average(), border.map { it.b }.average())

    val middle = buildList {
        for (y in height / 4 until height - height / 4) for (x in width / 4 until width - width / 4) add(at(x, y))
    }
    val item = middle.filter { it.distanceTo(background) > BACKGROUND_DISTANCE }.ifEmpty { middle }
    return item.groupingBy(::nearestColor).eachCount().maxByOrNull { it.value }?.key
}

/** Pixels closer than this to the background color, in CIE76 units, count as background. */
private const val BACKGROUND_DISTANCE = 12.0

private val swatches = ItemColor.entries.associateWith { Lab.of(it.argb) }

/** The app color nearest to [lab]. Lightness counts half, because lighting moves it more than hue. */
private fun nearestColor(lab: Lab): ItemColor = swatches.minBy { (_, swatch) ->
    sqrt(((lab.l - swatch.l) / 2).pow(2) + (lab.a - swatch.a).pow(2) + (lab.b - swatch.b).pow(2))
}.key

/**
 * The app color that best matches a cut-out item: each pixel at least half opaque votes for its nearest app color.
 * Null when less than [MIN_ITEM_SHARE] of the pixels are, which is a failed cut rather than an item.
 *
 * @param pixels ARGB pixels of the cut-out, transparent where the background was.
 */
fun cutoutColor(pixels: IntArray): ItemColor? {
    val item = pixels.filter { it ushr 24 >= OPAQUE_ALPHA }
    if (item.size < pixels.size * MIN_ITEM_SHARE) return null
    return item.groupingBy { nearestColor(Lab.of(it.toLong() or 0xFF000000)) }.eachCount().maxByOrNull { it.value }?.key
}

/** The items in the third S25 test filled 39% to 70% of their cut-outs. */
private const val MIN_ITEM_SHARE = 0.05

/** A pixel this opaque or more belongs to the item. Softer edge pixels are left out. */
private const val OPAQUE_ALPHA = 128

/** A rectangle of pixels in a picture. */
data class PixelBounds(val left: Int, val top: Int, val width: Int, val height: Int)

/**
 * The smallest rectangle around a cut-out's pixels that are at least half opaque, or null when none are.
 *
 * @param pixels ARGB pixels, row by row, [width] in each.
 */
fun itemBounds(pixels: IntArray, width: Int): PixelBounds? {
    var left = width
    var right = -1
    var top = -1
    var bottom = -1
    // A plain loop, because a cut-out has millions of pixels.
    for (i in pixels.indices) {
        if (pixels[i] ushr 24 < OPAQUE_ALPHA) continue
        left = minOf(left, i % width)
        right = maxOf(right, i % width)
        bottom = i / width
        if (top < 0) top = bottom
    }
    return if (top < 0) null else PixelBounds(left, top, right - left + 1, bottom - top + 1)
}

/** [pixels] laid over white, fully opaque, for models that take no transparency. */
fun onWhite(pixels: IntArray): IntArray = IntArray(pixels.size) { i ->
    val pixel = pixels[i]
    val alpha = pixel ushr 24
    fun channel(shift: Int) = (((pixel shr shift) and 0xFF) * alpha + 0xFF * (0xFF - alpha)) / 0xFF
    (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}
