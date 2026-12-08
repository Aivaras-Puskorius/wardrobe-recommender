package app.wardrobe.navigation

import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import app.wardrobe.AppContainer
import app.wardrobe.ui.theme.ThemeMode
import app.wardrobe.ui.theme.WardrobeTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
class SettingsFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun choosingDarkSetsTheAppTheme() {
        val container = AppContainer()
        composeRule.setContent { WardrobeTheme { WardrobeApp(container) } }

        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("System").assertIsSelected()
        composeRule.onNodeWithText("Dark").performClick()

        composeRule.onNodeWithText("Dark").assertIsSelected()
        assertEquals(ThemeMode.DARK, container.theme.mode.value)
    }

    @Test
    fun aChosenPlaceIsWhereTheOutfitsForecastIsFor() {
        composeRule.setContent { WardrobeTheme { WardrobeApp(AppContainer()) } }
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Location").performClick()
        composeRule.onNodeWithText("City").performTextInput("Vil")
        // The search waits for typing to pause.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Vilnius, Lithuania").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Vilnius").performClick()

        composeRule.onNodeWithText("Vilnius").assertIsDisplayed()
        composeRule.onNodeWithText("Outfits").performClick()
        composeRule.onNodeWithText("Vilnius · Today").assertIsDisplayed()
    }

    /** The system's Save and Open dialogs, which both answer with [file]. */
    private fun fileDialogs(file: File) = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                if (contract is ActivityResultContracts.CreateDocument) assertTrue("$input", (input as String).matches(Regex("clankdrobe-\\d{4}-\\d\\d-\\d\\d\\.zip")))
                dispatchResult(requestCode, Uri.fromFile(file))
            }
        }
    }

    private fun waitFor(text: String) = composeRule.waitUntil(10_000) {
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun anExportedWardrobeCanBeImportedAgain() {
        val file = File(RuntimeEnvironment.getApplication().cacheDir, "export.zip")
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides fileDialogs(file)) {
                WardrobeTheme { WardrobeApp(AppContainer()) }
            }
        }
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Export wardrobe").performScrollTo().performClick()
        waitFor("Wardrobe exported")
        composeRule.onNodeWithText("17 items are in the file, with their photos and ratings.").assertIsDisplayed()
        composeRule.onNodeWithText("Done").performClick()
        composeRule.onNodeWithText("Wardrobe exported").assertDoesNotExist()

        composeRule.onNodeWithText("Import wardrobe").performScrollTo().performClick()
        waitFor("Wardrobe imported")
        composeRule.onNodeWithText("Nothing new. 17 items were already here and stayed as they are.").assertIsDisplayed()
        composeRule.onNodeWithText("Done").performClick()

        composeRule.onNodeWithText("Remove sample items").performScrollTo().performClick()
        composeRule.onNode(hasText("Remove") and hasAnyAncestor(isDialog())).performClick()
        composeRule.onNodeWithText("Import wardrobe").performScrollTo().performClick()
        waitFor("17 items added.")
        composeRule.onNodeWithText("Done").performClick()
        // The sample items' section is called Wardrobe too.
        composeRule.onNode(hasText("Wardrobe") and hasClickAction()).performClick()
        composeRule.onNodeWithText("Black tee").assertIsDisplayed()
    }

    @Test
    fun anotherFileIsNotImported() {
        val file = File(RuntimeEnvironment.getApplication().cacheDir, "holiday.zip").apply { writeText("not a wardrobe") }
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides fileDialogs(file)) {
                WardrobeTheme { WardrobeApp(AppContainer()) }
            }
        }
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Import wardrobe").performScrollTo().performClick()
        waitFor("Import failed")
        composeRule.onNodeWithText("That file isn't a Clankdrobe export.").assertIsDisplayed()
    }

    @Test
    fun removingSampleItemsEmptiesTheSampleWardrobe() {
        composeRule.setContent { WardrobeTheme { WardrobeApp(AppContainer()) } }
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Remove sample items").performScrollTo().performClick()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.onNodeWithText("Remove sample items").performClick()
        composeRule.onNode(hasText("Remove") and hasAnyAncestor(isDialog())).performClick()

        composeRule.onNodeWithText("Remove sample items").assertDoesNotExist()
        composeRule.onNodeWithText("Wardrobe").performClick()
        composeRule.onNodeWithText("Your wardrobe is empty").assertIsDisplayed()
    }
}
