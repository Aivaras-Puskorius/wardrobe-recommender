package app.wardrobe.feature.outfits

import app.wardrobe.data.InMemoryRatingRepository
import app.wardrobe.data.InMemoryWardrobeRepository
import app.wardrobe.data.SampleData
import app.wardrobe.data.SampleWeather
import app.wardrobe.data.WeatherState
import app.wardrobe.data.itemIdsOf
import app.wardrobe.domain.engine.Reason
import app.wardrobe.domain.engine.ScoreTerm
import app.wardrobe.domain.engine.ScoredOutfit
import app.wardrobe.domain.model.Category
import app.wardrobe.domain.model.ItemColor
import app.wardrobe.domain.model.Pattern
import app.wardrobe.domain.model.Rating
import app.wardrobe.testing.FakeWeather
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OutfitResultsViewModelTest {

    private val today = LocalDate.of(2026, 10, 8)
    private val weather = SampleWeather { today }
    private var clock = Instant.parse("2026-10-08T08:00:00Z")
    private val ratings = InMemoryRatingRepository { clock }
    private lateinit var repository: InMemoryWardrobeRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        repository = InMemoryWardrobeRepository(SampleData.items)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(itemId: String, date: LocalDate = today) =
        OutfitResultsViewModel(itemId, date, repository, weather, ratings)

    private suspend fun OutfitResultsViewModel.settled() = uiState.first { it != OutfitResultsUiState.Loading }

    private suspend fun OutfitResultsViewModel.ready() = settled() as OutfitResultsUiState.Ready

    @Test
    fun theEngineBuildsTheOutfits() = runTest {
        val state = viewModel("dark-jeans").ready()
        assertEquals("dark-jeans", state.anchor.id)
        assertEquals(
            listOf(
                listOf("black-tee", "dark-jeans", "white-sneakers", "camel-coat"),
                listOf("oxford-shirt", "dark-jeans", "black-sneakers", "denim-jacket"),
                listOf("olive-overshirt", "dark-jeans", "black-sneakers", "olive-rain-jacket"),
            ),
            state.outfits.map { outfit -> outfit.items.map { it.id } },
        )
        assertEquals(
            listOf(
                OutfitTitle(ColorStory.ALL_NEUTRALS),
                OutfitTitle(ColorStory.ACCENT, ItemColor.LIGHT_BLUE),
                OutfitTitle(ColorStory.ACCENT, ItemColor.OLIVE),
            ),
            state.outfits.map { it.title },
        )
        assertEquals(
            listOf(Reason.NEUTRAL_BASE, Reason.LAYERS_FIT, Reason.LIGHT_DARK),
            state.outfits.first().why.map { it.reason },
        )
    }

    @Test
    fun anyItemCanGetOutfits() = runTest {
        assertTrue(viewModel("black-tee").ready().outfits.isNotEmpty())
    }

    @Test
    fun anItemThatFitsNoDayGetsNoOutfitsAndNoMissingCategory() = runTest {
        val state = viewModel("khaki-shorts").ready()
        assertTrue(state.outfits.isEmpty())
        assertNull(state.missing)
    }

    @Test
    fun aMissingCategoryIsReported() = runTest {
        SampleData.items.filter { it.category == Category.FOOTWEAR }.forEach { repository.delete(it.id) }
        val state = viewModel("dark-jeans").ready()
        assertTrue(state.outfits.isEmpty())
        assertEquals(Category.FOOTWEAR, state.missing)
    }

    @Test
    fun aMissingItemIsNotFound() = runTest {
        assertEquals(OutfitResultsUiState.NotFound, viewModel("missing").settled())
    }

    @Test
    fun showsTheWeatherOfTheChosenDay() = runTest {
        assertEquals(today.plusDays(1), viewModel("dark-jeans", today.plusDays(1)).ready().day.date)
    }

    @Test
    fun withoutAForecastThereAreNoOutfitsAndRetryFetchesOne() = runTest {
        val weather = FakeWeather(WeatherState.Unavailable)
        val viewModel = OutfitResultsViewModel("dark-jeans", today, repository, weather, ratings)
        assertEquals(OutfitResultsUiState.NoForecast, viewModel.settled())

        weather.afterRefresh = WeatherState.Ready(SampleData.forecast(today), Instant.EPOCH, refreshFailed = false)
        viewModel.retry()
        assertEquals(listOf(true), weather.refreshes)
        assertTrue(viewModel.ready().outfits.isNotEmpty())
    }

    @Test
    fun aDayThatLeftTheForecastFallsBackToItsFirstDay() = runTest {
        assertEquals(today, viewModel("dark-jeans", today.minusDays(1)).ready().day.date)
    }

    @Test
    fun deletingAnItemRebuildsTheOutfitsWithoutIt() = runTest {
        repository.delete("camel-coat")
        val outfits = viewModel("dark-jeans").ready().outfits
        assertTrue(outfits.isNotEmpty())
        assertTrue(outfits.none { outfit -> outfit.items.any { it.id == "camel-coat" } })
    }

    /** A wardrobe with one outfit for Dark jeans, so a dislike can't push it off the screen. */
    @Test
    fun ratingAgainClearsItAndTheOtherRatingReplacesIt() = runTest {
        val kept = setOf("black-tee", "dark-jeans", "black-sneakers", "camel-coat")
        SampleData.items.filterNot { it.id in kept }.forEach { repository.delete(it.id) }
        val viewModel = viewModel("dark-jeans")
        val id = viewModel.ready().outfits.single().id
        viewModel.rate(id, Rating.LIKED)
        assertEquals(Rating.LIKED, viewModel.ready().outfits.first { it.id == id }.rating)

        viewModel.rate(id, Rating.DISLIKED)
        assertEquals(Rating.DISLIKED, viewModel.ready().outfits.first { it.id == id }.rating)

        viewModel.rate(id, Rating.DISLIKED)
        assertNull(viewModel.ready().outfits.first { it.id == id }.rating)
    }

    /** T41 of docs/ENGINE.md: a rating changes the taste at once (user, 2026-11-21). */
    @Test
    fun aRatingChangesTheOrderAtOnce() = runTest {
        val viewModel = viewModel("dark-jeans")
        val (outfit1, outfit2, outfit3) = viewModel.ready().outfits.map { it.id }
        viewModel.rate(outfit3, Rating.LIKED)
        assertEquals(listOf(outfit3, outfit2, outfit1), viewModel.ready().outfits.map { it.id })
        assertEquals(Reason.TASTE_OUTFIT, viewModel.ready().outfits.first().why.last().reason)

        viewModel.rate(outfit1, Rating.DISLIKED)
        assertTrue(viewModel.ready().outfits.none { it.id == outfit1 })
    }

    @Test
    fun ratingsBeforeStartOverDoNotChangeTheOrder() = runTest {
        val viewModel = viewModel("dark-jeans")
        val before = viewModel.ready().outfits.map { it.id }
        ratings.rate(itemIdsOf(before[2]), Rating.LIKED)
        clock = clock.plusSeconds(60)
        ratings.startTasteOver()
        assertEquals(before, viewModel.ready().outfits.map { it.id })
    }

    @Test
    fun moreOutfitsAddsTheNextThree() = runTest {
        val viewModel = viewModel("dark-jeans")
        val first = viewModel.ready()
        assertEquals(3, first.outfits.size)
        assertTrue(first.canShowMore)

        viewModel.showMore()
        val more = viewModel.ready().outfits
        assertEquals(6, more.size)
        assertEquals(first.outfits.map { it.id }, more.take(3).map { it.id })
    }

    @Test
    fun theButtonGoesAwayWhenNoOutfitIsLeft() = runTest {
        val kept = setOf("black-tee", "dark-jeans", "black-sneakers", "camel-coat")
        SampleData.items.filterNot { it.id in kept }.forEach { repository.delete(it.id) }
        val state = viewModel("dark-jeans").ready()
        assertEquals(1, state.outfits.size)
        assertFalse(state.canShowMore)
    }

    @Test
    fun aRatingOutlivesTheScreen() = runTest {
        val id = viewModel("dark-jeans").let { first ->
            first.ready().outfits[0].id.also { first.rate(it, Rating.LIKED) }
        }
        assertEquals(Rating.LIKED, viewModel("dark-jeans").ready().outfits.first { it.id == id }.rating)
        assertEquals(listOf(id.split("+").toSet()), ratings.ratings.first().map { it.itemIds })
    }

    /** A black sweater with a teal graphic: the accent is the second color, not the main one. */
    @Test
    fun theTitleNamesAPatternsAccent() {
        val flame = SampleData.items.first { it.id == "cream-knit" }
            .copy(color = ItemColor.BLACK, pattern = Pattern.GRAPHIC, secondColor = ItemColor.TEAL)
        val outfit = ScoredOutfit(emptyList(), listOf(ScoreTerm(Reason.SINGLE_ACCENT, 3, listOf(flame))))
        assertEquals(listOf(OutfitTitle(ColorStory.ACCENT, ItemColor.TEAL)), outfitTitles(listOf(outfit)))
    }

    @Test
    fun outfitsWithTheSameTitleAreNumbered() {
        fun accent(color: ItemColor) = ScoredOutfit(
            items = emptyList(),
            terms = listOf(ScoreTerm(Reason.SINGLE_ACCENT, 3, listOf(SampleData.items.first().copy(color = color)))),
        )
        val neutral = ScoredOutfit(emptyList(), listOf(ScoreTerm(Reason.NEUTRAL_BASE, 3)))
        val unrelated = ScoredOutfit(emptyList(), listOf(ScoreTerm(Reason.LAYERS_FIT, 2)))
        assertEquals(
            listOf(
                OutfitTitle(ColorStory.ACCENT, ItemColor.OLIVE),
                OutfitTitle(ColorStory.ALL_NEUTRALS),
                OutfitTitle(ColorStory.ACCENT, ItemColor.OLIVE, number = 2),
                OutfitTitle(ColorStory.MIXED),
            ),
            outfitTitles(listOf(accent(ItemColor.OLIVE), neutral, accent(ItemColor.OLIVE), unrelated)),
        )
    }
}
