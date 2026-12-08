package app.wardrobe.feature.item

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import app.wardrobe.domain.model.Fit
import app.wardrobe.domain.model.Garment
import app.wardrobe.domain.model.ItemColor
import app.wardrobe.domain.model.ItemSuggestion
import app.wardrobe.domain.model.Material
import app.wardrobe.domain.model.Pattern
import app.wardrobe.domain.model.Season
import app.wardrobe.domain.model.Warmth
import app.wardrobe.testing.captureInTheme
import app.wardrobe.testing.captureScreenInTheme
import app.wardrobe.ui.theme.WardrobeTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
class AddItemScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val suggested = ItemForm(
        name = "Green sweater",
        nameEditedByUser = false,
        garment = Garment.SWEATER,
        color = ItemColor.GREEN,
        material = Material.WOOL,
        materialEditedByUser = false,
        fit = Fit.REGULAR,
        photo = null,
        warmth = Warmth.MEDIUM,
        warmthEditedByUser = false,
        seasons = emptySet(),
        suggestion = ItemSuggestion(Garment.SWEATER, ItemColor.GREEN),
    )

    @Test
    fun chooseSource() = composeRule.captureInTheme { AddItem(AddItemStep.ChooseSource) }

    @Test
    fun analyzing() = composeRule.captureInTheme { AddItem(AddItemStep.Analyzing) }

    @Test
    fun suggestion() = composeRule.captureInTheme { AddItem(AddItemStep.Details(suggested)) }

    /** Recognition found only the color, so no type, material or warmth is picked. */
    private val colorOnly = suggested.copy(
        name = "",
        garment = null,
        material = null,
        warmth = null,
        suggestion = ItemSuggestion(garment = null, color = ItemColor.GREEN),
    )

    @Test
    fun colorOnlySuggestion() = composeRule.captureInTheme { AddItem(AddItemStep.Details(colorOnly)) }

    @Test
    fun typeMissingError() = composeRule.captureInTheme {
        AddItem(AddItemStep.Details(colorOnly.copy(showErrors = true)))
    }

    @Test
    fun suggestionDark() = composeRule.captureInTheme(darkTheme = true) {
        AddItem(AddItemStep.Details(suggested))
    }

    /** Recognition also suggested the pattern, the second color and the material. */
    @Test
    fun patternSuggestion() {
        val form = suggested.copy(
            pattern = Pattern.STRIPED,
            secondColor = ItemColor.CREAM,
            suggestion = ItemSuggestion(
                Garment.SWEATER, ItemColor.GREEN, Material.WOOL, Pattern.STRIPED, ItemColor.CREAM,
            ),
        )
        composeRule.setContent { WardrobeTheme { AddItem(AddItemStep.Details(form)) } }
        composeRule.onNodeWithText("Material").performScrollTo()
        composeRule.onRoot().captureRoboImage()
    }

    /** The pattern and second color rows, with the error a failed save shows. */
    @Test
    fun secondColorMissing() {
        val form = suggested.copy(pattern = Pattern.STRIPED, seasons = setOf(Season.WINTER), showErrors = true)
        composeRule.setContent { WardrobeTheme { AddItem(AddItemStep.Details(form)) } }
        composeRule.onNodeWithText("Pick a second color").performScrollTo()
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun validationErrors() = composeRule.captureInTheme {
        AddItem(AddItemStep.Details(suggested.copy(name = "", nameEditedByUser = true, showErrors = true)))
    }

    @Test
    fun discardDialog() = composeRule.captureScreenInTheme {
        AddItem(AddItemStep.Details(suggested), showDiscardDialog = true)
    }

    @Composable
    private fun AddItem(step: AddItemStep, showDiscardDialog: Boolean = false) {
        AddItemContent(
            step = step,
            onClose = {},
            onTakePhoto = {},
            onPickPhoto = {},
            onFormChange = {},
            onSave = {},
            onTry = {},
            showDiscardDialogInitially = showDiscardDialog,
        )
    }
}
