package app.wardrobe.data

import app.wardrobe.domain.model.Garment
import app.wardrobe.domain.model.ItemColor
import app.wardrobe.domain.model.ItemSuggestion
import app.wardrobe.domain.model.Material
import app.wardrobe.domain.model.Pattern
import org.json.JSONException
import org.json.JSONObject

/**
 * What the app asks Gemini Nano about a picture of one item.
 *
 * On the S25 (2026-12-08), from photos of 50 real clothes, the app suggested the right type for 47, the right main color
 * for 37, the right pattern for 46 and the right material for 39. The app's own models got 32 types and 37 colors.
 *
 * WARN: those numbers hold for these exact words. Try any change on real photos first. A type, color, pattern or
 * material added to the app must be added here too, which NanoAnswerTest checks.
 */
val NANO_PROMPT = """
    The photo shows one piece of clothing or one pair of footwear. Describe it for a wardrobe app. Ignore the hanger, the background and any other clothes.

    "type" is exactly one of:
    t_shirt: short sleeves, no buttons and no collar
    tank_top: no sleeves
    polo: short sleeves, a collar and a few buttons at the neck
    long_sleeve: a thin top with long sleeves, not knitted, without buttons down the whole front
    shirt: a collar and buttons down the whole front, long or short sleeves
    flannel_shirt: a checked shirt with buttons down the whole front
    turtleneck: a high, close collar around the neck
    sweatshirt: a thick cotton pullover without a hood
    hoodie: a pullover or zip top with a hood
    sweater: a knitted pullover
    jeans, trousers, sweatpants, shorts, skirt
    sneakers: sports shoes
    shoes: other low shoes, such as leather shoes
    boots: cover the ankle
    jacket: short outerwear
    fleece: a fleece jacket
    coat: long outerwear

    "color" is the garment's main color, exactly one of: white, cream, beige, camel, brown, grey, black, navy, denim, light_blue, blue, teal, green, olive, yellow, orange, red, burgundy, pink, purple

    "pattern" is exactly one of:
    plain: one color
    striped
    checked
    graphic: a picture, logo or text on a plain base
    all_over: any other pattern over the whole garment

    "second_color" is the other main color of a garment that is not plain, from the same list of colors, or none

    "material" is exactly one of: cotton, linen, wool, denim, leather, synthetic, waterproof

    Answer with one line of JSON and nothing else, like this:
    {"type": "...", "color": "...", "pattern": "...", "second_color": "...", "material": "..."}
""".trimIndent()

/**
 * The suggestion in Gemini Nano's [answer] to [NANO_PROMPT], or null when it names no type the app has. Other values
 * the app doesn't have are left out, and so is a pattern without two different colors.
 */
fun suggestionFromAnswer(answer: String): ItemSuggestion? {
    // The model sometimes wraps the JSON in other text.
    val start = answer.indexOf('{')
    val end = answer.lastIndexOf('}')
    if (start < 0 || end < start) return null
    val json = try {
        JSONObject(answer.substring(start, end + 1))
    } catch (e: JSONException) {
        return null
    }
    val garment = json.value("type", Garment.entries) ?: return null
    val color = json.value("color", ItemColor.entries)
    val material = json.value("material", Material.entries)
    val pattern = json.value("pattern", Pattern.entries)
    val secondColor = json.value("second_color", ItemColor.entries)
    return when {
        pattern == Pattern.PLAIN -> ItemSuggestion(garment, color, material, pattern)
        color == null || secondColor == null || secondColor == color -> ItemSuggestion(garment, color, material)
        pattern == null -> ItemSuggestion(garment, color, material)
        else -> ItemSuggestion(garment, color, material, pattern, secondColor)
    }
}

/** The one of [values] that the text at [key] names, however it writes capitals, spaces and hyphens. */
private fun <T : Enum<T>> JSONObject.value(key: String, values: List<T>): T? {
    val name = (opt(key) as? String)?.trim()?.uppercase()?.replace(' ', '_')?.replace('-', '_')
    return values.find { it.name == name }
}
