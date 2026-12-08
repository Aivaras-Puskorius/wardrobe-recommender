package app.wardrobe.testing

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.wardrobe.data.InMemoryRatingRepository
import app.wardrobe.data.InMemoryWardrobeRepository
import app.wardrobe.data.SampleData
import app.wardrobe.data.SampleWeather
import app.wardrobe.domain.engine.Taste
import app.wardrobe.domain.model.OutfitRating
import app.wardrobe.domain.model.Rating
import app.wardrobe.feature.outfits.OutfitGeneratorContent
import app.wardrobe.feature.outfits.OutfitGeneratorUiState
import app.wardrobe.feature.outfits.OutfitResultsContent
import app.wardrobe.feature.outfits.OutfitResultsUiState
import app.wardrobe.feature.outfits.OutfitResultsViewModel
import app.wardrobe.feature.settings.SettingsScreen
import app.wardrobe.feature.taste.TasteProfileContent
import app.wardrobe.feature.taste.TasteProfileUiState
import app.wardrobe.ui.theme.ThemeMode
import app.wardrobe.ui.theme.WardrobeTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What TalkBack users get beyond the visible text: headings to jump between and labels for icons. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
class AccessibilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 10, 8)
    private val forecast = SampleData.forecast(today)

    @Test
    fun outfitTitlesAreHeadings() {
        val state = runBlocking {
            OutfitResultsViewModel(
                "dark-jeans", today, InMemoryWardrobeRepository(SampleData.items), SampleWeather { today },
                InMemoryRatingRepository(),
            ).uiState.first { it is OutfitResultsUiState.Ready }
        }
        composeRule.setContent { WardrobeTheme { OutfitResultsContent(state, onBack = {}, onRate = { _, _ -> }, onShowMore = {}, onRetry = {}) } }
        composeRule.onNodeWithText("All neutrals").assert(isHeading())
    }

    @Test
    fun settingsSectionsAreHeadings() {
        composeRule.setContent {
            WardrobeTheme { SettingsScreen(ThemeMode.SYSTEM, {}, SampleData.places.first(), onOpenLocation = {}, onOpenTasteProfile = {}, sampleItemCount = 17, onRemoveSampleItems = {}, onExport = {}, onImport = {}, versionName = "0.1.0") }
        }
        composeRule.onNodeWithText("Appearance").assert(isHeading())
        composeRule.onNodeWithText("Outfit ideas").assert(isHeading())
    }

    @Test
    fun dayChipsSayTheWeather() {
        val items = SampleData.items
        composeRule.setContent {
            WardrobeTheme {
                OutfitGeneratorContent(
                    state = OutfitGeneratorUiState.Ready(items, null, forecast, forecast.days[0]),
                    onSelectItem = {},
                    onSelectDay = {},
                    onShowOutfits = { _, _ -> },
                    onOpenHistory = {},
                    onRetry = {},
                )
            }
        }
        composeRule.onNodeWithText("Tomorrow").assertContentDescriptionContains("Rain")
        composeRule.onNodeWithText("Start from").assert(isHeading())
    }

    @Test
    fun tasteProfileSectionsAreHeadings() {
        val taste = Taste.of(
            listOf(
                OutfitRating(setOf("olive-overshirt", "dark-jeans", "black-sneakers", "olive-rain-jacket"), Rating.LIKED, Instant.EPOCH),
                OutfitRating(setOf("black-tee", "dark-jeans", "white-sneakers", "camel-coat"), Rating.DISLIKED, Instant.EPOCH),
            ),
            SampleData.items,
        )
        composeRule.setContent {
            WardrobeTheme {
                TasteProfileContent(TasteProfileUiState.Ready(2, null, taste.liked, taste.avoided), onBack = {}, onStartOver = {})
            }
        }
        composeRule.onNodeWithText("You like").assert(isHeading())
        composeRule.onNodeWithText("You avoid").assert(isHeading())
    }
}
