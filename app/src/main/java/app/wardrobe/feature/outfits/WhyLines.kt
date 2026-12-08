package app.wardrobe.feature.outfits

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.wardrobe.R
import app.wardrobe.domain.engine.Reason
import app.wardrobe.domain.engine.ScoreTerm
import app.wardrobe.domain.model.Category
import app.wardrobe.domain.model.ClothingItem
import app.wardrobe.domain.model.DayForecast
import app.wardrobe.domain.model.Garment
import app.wardrobe.domain.model.Pattern
import app.wardrobe.domain.model.WeatherCondition
import app.wardrobe.ui.label
import app.wardrobe.ui.pluralLabel

// Turns the engine's titles and score terms into English sentences, like Labels.kt does for single values.

@Composable
fun OutfitTitle.text(): String {
    val base = when (story) {
        ColorStory.ALL_NEUTRALS -> stringResource(R.string.title_all_neutrals)
        ColorStory.ACCENT -> stringResource(R.string.title_accent, colorName(capitalized = true))
        ColorStory.TONAL -> stringResource(R.string.title_tonal, colorName(capitalized = false))
        ColorStory.NEIGHBORING -> stringResource(R.string.title_neighboring)
        ColorStory.OPPOSITE -> stringResource(R.string.title_opposite)
        ColorStory.MIXED -> stringResource(R.string.title_mixed)
    }
    return number?.let { stringResource(R.string.title_numbered, base, it) } ?: base
}

@Composable
private fun OutfitTitle.colorName(capitalized: Boolean): String {
    val name = color?.let { stringResource(it.label()) }.orEmpty()
    return if (capitalized) name else name.lowercase()
}

/** The sentence for one reason, or null for the reasons that only lower the score. */
@Composable
fun ScoreTerm.whyLine(day: DayForecast): String? = when (reason) {
    Reason.LAYERS_FIT -> {
        val outerwear = items.firstOrNull { it.category == Category.OUTERWEAR }
        val top = items.first { it.category == Category.TOP }
        if (outerwear != null) {
            stringResource(R.string.why_layers_outerwear, outerwear.describe(), top.describe(), day.minTemperatureC)
        } else {
            stringResource(R.string.why_layers_no_outerwear, top.describe(), day.minTemperatureC, day.maxTemperatureC)
        }
    }
    // WARN: the rain and snow lines say "is" for the outerwear and "are" for the footwear. That fits
    // jackets, coats, sneakers and boots. A new garment that breaks this needs its own sentence.
    Reason.RAIN_READY -> {
        val (outerwear, footwear) = items
        val material = stringResource(footwear.material.label()).lowercase()
        if (day.condition == WeatherCondition.SNOW) {
            stringResource(R.string.why_snow, outerwear.describe(), footwear.describe(), material)
        } else {
            stringResource(
                R.string.why_rain,
                outerwear.describe(),
                footwear.describe(),
                material,
                day.precipitationChancePercent,
            )
        }
    }
    Reason.WARM_WOOL -> stringResource(R.string.why_warm_wool, joinWithAnd(items.map { it.describe() }), day.minTemperatureC)
    Reason.COOL_FABRIC -> {
        val top = items.single()
        stringResource(R.string.why_cool_fabric, stringResource(top.material.label()), top.describe(), day.maxTemperatureC)
    }
    Reason.NEUTRAL_BASE -> {
        val colors = items.flatMap { it.colors }.distinct().map { stringResource(it.label()).lowercase() }
        if (colors.size == 1) {
            stringResource(R.string.why_neutral_one_color, colors.single().capitalized())
        } else {
            stringResource(R.string.why_neutral_colors, joinWithAnd(colors).capitalized())
        }
    }
    Reason.SINGLE_ACCENT -> if (items.size == 1 && !fromPattern) {
        stringResource(R.string.why_single_accent_item, items.single().describe())
    } else {
        stringResource(R.string.why_single_accent_color, stringResource(accents.first().label()))
    }
    Reason.TONAL -> accentPairLine(R.string.why_tonal, R.string.why_tonal_colors)
    Reason.ANALOGOUS -> accentPairLine(R.string.why_analogous, R.string.why_analogous_colors)
    Reason.COMPLEMENTARY -> accentPairLine(R.string.why_complementary, R.string.why_complementary_colors)
    Reason.PATTERN_COLORS -> {
        val (first, second) = accents.map { stringResource(it.label()) }
        stringResource(R.string.why_pattern_colors, first, second.lowercase(), items.single().describePattern())
    }
    Reason.PICKS_UP -> {
        val (echo, patterned) = items
        stringResource(
            if (echo.garment in PLURAL_GARMENTS) R.string.why_picks_up_plural else R.string.why_picks_up,
            echo.describe(),
            stringResource(echo.color.label()).lowercase(),
            patterned.describePattern(),
        )
    }
    Reason.BALANCED_FIT -> {
        val (top, bottom) = items
        stringResource(
            R.string.why_balanced_fit,
            stringResource(top.fit.label()).lowercase(),
            top.describe(),
            stringResource(bottom.fit.label()).lowercase(),
            bottom.describe(),
        )
    }
    Reason.LIGHT_DARK -> stringResource(R.string.why_light_dark, items.single().describe())
    Reason.OUTDOOR_HOLDS -> stringResource(R.string.why_outdoor_holds, items.single().describe())
    Reason.TASTE_OUTFIT -> stringResource(R.string.why_taste_outfit)
    Reason.TASTE_COLORS -> stringResource(
        R.string.why_taste_pair,
        stringResource(items[0].color.label()).lowercase(),
        stringResource(items[1].color.label()).lowercase(),
    )
    Reason.TASTE_GARMENTS -> stringResource(
        R.string.why_taste_pair,
        stringResource(items[0].garment.pluralLabel()).lowercase(),
        stringResource(items[1].garment.pluralLabel()).lowercase(),
    )
    Reason.PATTERN_CLASH, Reason.OUT_OF_SEASON, Reason.RECENT_REPEAT -> null
}

/** True when one of the term's items is patterned. Color lines then name colors, since no one item stands for one. */
private val ScoreTerm.fromPattern: Boolean get() = items.any { it.pattern != Pattern.PLAIN }

/** The sentence for two accents: [ofItems] names the two items, [ofColors] the two colors when a pattern has one. */
@Composable
private fun ScoreTerm.accentPairLine(@StringRes ofItems: Int, @StringRes ofColors: Int): String =
    if (fromPattern) {
        val (first, second) = accents.map { stringResource(it.label()) }
        stringResource(ofColors, first, second.lowercase())
    } else {
        stringResource(ofItems, items[0].describe(), items[1].describe())
    }

/**
 * An item as a sentence refers to it: its color and garment in lower case, such as "light blue shirt", or
 * "red and black striped sweater" when it has a pattern.
 */
@Composable
private fun ClothingItem.describe(): String {
    val main = stringResource(color.label())
    val second = secondColor?.let { stringResource(it.label()) }
    return when {
        pattern == Pattern.PLAIN -> "$main ${stringResource(garment.label())}"
        second == null -> "$main ${describePattern()}"
        pattern == Pattern.GRAPHIC -> stringResource(R.string.describe_graphic, main, stringResource(garment.label()), second)
        else -> stringResource(R.string.describe_pattern, main, second, describePattern())
    }.lowercase()
}

/** A patterned item without its colors, such as "striped sweater". */
@Composable
private fun ClothingItem.describePattern(): String {
    val format = when (pattern) {
        Pattern.PLAIN -> return stringResource(garment.label()).lowercase()
        Pattern.STRIPED -> R.string.describe_striped_item
        Pattern.CHECKED -> R.string.describe_checked_item
        Pattern.GRAPHIC -> R.string.describe_graphic_item
        Pattern.ALL_OVER -> R.string.describe_all_over_item
    }
    return stringResource(format, stringResource(garment.label())).lowercase()
}

/** The garments that take a plural verb. */
private val PLURAL_GARMENTS = setOf(
    Garment.JEANS, Garment.TROUSERS, Garment.SWEATPANTS, Garment.SHORTS, Garment.SNEAKERS, Garment.SHOES, Garment.BOOTS,
)

/** "a", "a and b", "a, b and c". */
@Composable
private fun joinWithAnd(parts: List<String>): String =
    if (parts.size == 1) parts.single() else stringResource(R.string.list_and, parts.dropLast(1).joinToString(", "), parts.last())

private fun String.capitalized() = replaceFirstChar { it.uppercase() }
