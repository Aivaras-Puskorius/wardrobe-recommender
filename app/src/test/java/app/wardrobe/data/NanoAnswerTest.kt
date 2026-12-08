package app.wardrobe.data

import app.wardrobe.domain.model.Garment
import app.wardrobe.domain.model.ItemColor
import app.wardrobe.domain.model.ItemSuggestion
import app.wardrobe.domain.model.Material
import app.wardrobe.domain.model.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Runs with Robolectric because org.json is part of Android. */
@RunWith(RobolectricTestRunner::class)
class NanoAnswerTest {

    private fun answer(
        type: String = "t_shirt",
        color: String = "black",
        pattern: String = "plain",
        secondColor: String = "none",
        material: String = "cotton",
    ) = """{"type": "$type", "color": "$color", "pattern": "$pattern", "second_color": "$secondColor", "material": "$material"}"""

    /** The answer for the flame sweater on the S25, 2026-12-08. */
    @Test
    fun readsEveryField() {
        assertEquals(
            ItemSuggestion(Garment.SWEATER, ItemColor.BLACK, Material.COTTON, Pattern.GRAPHIC, ItemColor.LIGHT_BLUE),
            suggestionFromAnswer(answer("sweater", "black", "graphic", "light_blue", "cotton")),
        )
    }

    @Test
    fun aPlainItemHasNoSecondColor() {
        assertEquals(
            ItemSuggestion(Garment.SNEAKERS, ItemColor.RED, Material.SYNTHETIC, Pattern.PLAIN, secondColor = null),
            suggestionFromAnswer(answer("sneakers", "red", "plain", "white", "synthetic")),
        )
    }

    /** The app's patterns have two colors. On the S25 a plain blue shirt came back checked with no second color. */
    @Test
    fun aPatternWithoutItsOwnSecondColorIsDropped() {
        for (second in listOf("none", "blue", "turquoise-ish")) {
            val suggestion = checkNotNull(suggestionFromAnswer(answer("shirt", "blue", "checked", second)))
            assertEquals(second, null to null, suggestion.pattern to suggestion.secondColor)
        }
    }

    @Test
    fun aPatternWithoutAMainColorIsDropped() {
        val suggestion = checkNotNull(suggestionFromAnswer(answer("shirt", "rainbow", "striped", "red")))
        assertEquals(ItemSuggestion(Garment.SHIRT, color = null, Material.COTTON), suggestion)
    }

    /** The S25 gave " beige" and " white" for three of the 50 items. */
    @Test
    fun straySpacesCapitalsAndHyphensDoNotMatter() {
        assertEquals(
            ItemSuggestion(Garment.T_SHIRT, ItemColor.LIGHT_BLUE, Material.COTTON, Pattern.ALL_OVER, ItemColor.BEIGE),
            suggestionFromAnswer(answer("T-Shirt", "light blue", "all-over", " beige", "Cotton ")),
        )
    }

    /** The S25 gave the pattern "denim" for denim shorts. */
    @Test
    fun valuesTheAppDoesNotHaveAreLeftOut() {
        assertEquals(
            ItemSuggestion(Garment.SHORTS, ItemColor.GREY, material = null),
            suggestionFromAnswer(answer("shorts", "grey", "denim", "black", "corduroy")),
        )
    }

    @Test
    fun missingFieldsAreLeftOut() {
        assertEquals(ItemSuggestion(Garment.COAT, color = null), suggestionFromAnswer("""{"type": "coat"}"""))
    }

    @Test
    fun valuesThatAreNotTextAreLeftOut() {
        assertEquals(
            ItemSuggestion(Garment.COAT, color = null),
            suggestionFromAnswer("""{"type": "coat", "color": null, "pattern": 3, "second_color": [], "material": {}}"""),
        )
    }

    @Test
    fun textAroundTheJsonDoesNotMatter() {
        assertEquals(Garment.POLO, suggestionFromAnswer("Here it is:\n```json\n${answer("polo")}\n```\n")?.garment)
    }

    @Test
    fun anAnswerWithoutATypeTheAppHasIsNoSuggestion() {
        assertNull(suggestionFromAnswer(answer(type = "dress")))
        assertNull(suggestionFromAnswer("""{"color": "red"}"""))
    }

    @Test
    fun anAnswerThatIsNotJsonIsNoSuggestion() {
        for (text in listOf("", "A black T-shirt.", "{", "}{", "{\"type\": \"t_shirt\", \"col")) {
            assertNull(text, suggestionFromAnswer(text))
        }
    }

    /** A value added to the app but not to the prompt would never be suggested. */
    @Test
    fun thePromptNamesEveryValue() {
        val words = Regex("[a-z_]+").findAll(NANO_PROMPT).map { it.value }.toSet()
        val values = Garment.entries + ItemColor.entries + Pattern.entries + Material.entries
        val missing = values.map { it.name.lowercase() }.filter { it !in words }
        assertTrue("Not in the prompt: $missing", missing.isEmpty())
    }
}
