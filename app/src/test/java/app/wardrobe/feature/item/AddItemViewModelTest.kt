package app.wardrobe.feature.item

import app.wardrobe.data.InMemoryWardrobeRepository
import app.wardrobe.data.PhotoStore
import app.wardrobe.domain.model.Category
import app.wardrobe.domain.model.ClothingItem
import app.wardrobe.domain.model.Fit
import app.wardrobe.domain.model.Garment
import app.wardrobe.domain.model.ItemColor
import app.wardrobe.domain.model.ItemSuggestion
import app.wardrobe.domain.model.Material
import app.wardrobe.domain.model.Season
import app.wardrobe.domain.model.Warmth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AddItemViewModelTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val suggestion = ItemSuggestion(Garment.SWEATER, ItemColor.GREEN)
    private var nextSuggestion = suggestion
    private val recognizedFiles = mutableListOf<File>()
    private lateinit var photoStore: PhotoStore
    private lateinit var repository: InMemoryWardrobeRepository
    private lateinit var viewModel: AddItemViewModel

    @Before
    fun setUp() {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        photoStore = PhotoStore(folder.root)
        repository = InMemoryWardrobeRepository(emptyList())
        viewModel = AddItemViewModel(
            repository = repository,
            recognize = { file -> recognizedFiles += file; nextSuggestion },
            defaultName = { garment, color -> "$color $garment" },
            photoStore = photoStore,
            newId = { "new-id" },
            ioDispatcher = dispatcher,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun form() = (viewModel.step.value as AddItemStep.Details).form

    @Test
    fun startsAtSourceChoice() {
        assertEquals(AddItemStep.ChooseSource, viewModel.step.value)
    }

    @Test
    fun aPhotoFromTheCameraIsRecognized() {
        val file = viewModel.startCamera()
        file.writeBytes(byteArrayOf(1, 2, 3))
        viewModel.cameraFinished(saved = true)
        assertEquals(file.name, form().photo)
        assertEquals(photoStore.file(file.name), file)
    }

    @Test
    fun aCancelledCameraDeletesTheFileAndStaysOnSourceChoice() {
        val file = viewModel.startCamera()
        viewModel.cameraFinished(saved = false)
        assertEquals(AddItemStep.ChooseSource, viewModel.step.value)
        assertTrue(!file.exists())
    }

    @Test
    fun aPickedPhotoIsCopiedAndRecognized() {
        viewModel.usePickedPhoto { byteArrayOf(4, 5, 6).inputStream() }
        val photo = form().photo!!
        assertEquals(listOf<Byte>(4, 5, 6), photoStore.file(photo).readBytes().toList())
    }

    @Test
    fun aPhotoThatCannotBeReadShowsAnErrorAndStaysOnSourceChoice() {
        viewModel.usePickedPhoto { throw IOException("gone") }
        assertEquals(AddItemStep.ChooseSource, viewModel.step.value)
        assertTrue(viewModel.photoError.value)
        viewModel.photoErrorShown()
        assertTrue(!viewModel.photoError.value)
    }

    @Test
    fun recognitionPrefillsTheSuggestionAndADefaultName() {
        viewModel.recognizePhoto(PHOTO)
        val form = form()
        assertEquals(Garment.SWEATER, form.garment)
        assertEquals(ItemColor.GREEN, form.color)
        assertEquals(suggestion, form.suggestion)
        assertEquals("GREEN SWEATER", form.name)
        assertTrue(form.seasons.isEmpty())
    }

    @Test
    fun changingTheColorRenamesWhileTheNameIsUntouched() {
        viewModel.recognizePhoto(PHOTO)
        viewModel.update(ItemFormChange.SetColor(ItemColor.NAVY))
        assertEquals("NAVY SWEATER", form().name)
    }

    @Test
    fun aTypedNameIsKept() {
        viewModel.recognizePhoto(PHOTO)
        viewModel.update(ItemFormChange.SetName("My jumper"))
        viewModel.update(ItemFormChange.SetGarment(Garment.COAT))
        assertEquals("My jumper", form().name)
    }

    @Test
    fun theMaterialFollowsTheGarmentUntilTheUserPicksOne() {
        viewModel.recognizePhoto(PHOTO)
        assertEquals(Material.WOOL, form().material)
        viewModel.update(ItemFormChange.SetGarment(Garment.JEANS))
        assertEquals(Material.DENIM, form().material)

        viewModel.update(ItemFormChange.SetMaterial(Material.LINEN))
        viewModel.update(ItemFormChange.SetGarment(Garment.SHIRT))
        assertEquals(Material.LINEN, form().material)
    }

    @Test
    fun recognitionLooksAtThePhotoFile() {
        viewModel.recognizePhoto(PHOTO)
        assertEquals(listOf(photoStore.file(PHOTO)), recognizedFiles)
    }

    /** A preselected first type looked like a guess on the S25, so an unknown type stays unpicked. */
    @Test
    fun aColorOnlySuggestionLeavesTheTypeUnpicked() {
        nextSuggestion = ItemSuggestion(garment = null, color = ItemColor.NAVY)
        viewModel.recognizePhoto(PHOTO)
        assertNull(form().garment)
        assertNull(form().material)
        assertNull(form().warmth)
        assertEquals("", form().name)
        assertEquals(ItemColor.NAVY, form().color)
        assertEquals(nextSuggestion, form().suggestion)
    }

    @Test
    fun pickingTheTypeFillsInTheNameMaterialAndWarmth() {
        nextSuggestion = ItemSuggestion(garment = null, color = ItemColor.NAVY)
        viewModel.recognizePhoto(PHOTO)
        viewModel.update(ItemFormChange.SetColor(ItemColor.GREY))
        assertEquals("", form().name)
        viewModel.update(ItemFormChange.SetGarment(Garment.SHORTS))
        assertEquals("GREY SHORTS", form().name)
        assertEquals(Material.COTTON, form().material)
        assertEquals(Warmth.LIGHT, form().warmth)
    }

    /** Sweatpants are a type of their own since the third S25 test (user, 2026-11-09). Recognition can't tell them. */
    @Test
    fun sweatpantsAreCottonAndMediumWarmth() {
        nextSuggestion = ItemSuggestion(Garment.TROUSERS, ItemColor.GREY)
        viewModel.recognizePhoto(PHOTO)
        viewModel.update(ItemFormChange.SetGarment(Garment.SWEATPANTS))
        assertEquals("GREY SWEATPANTS", form().name)
        assertEquals(Material.COTTON, form().material)
        assertEquals(Warmth.MEDIUM, form().warmth)
        assertEquals(Category.BOTTOM, Garment.SWEATPANTS.category)
    }

    /** Plain long-sleeve tops left the sweaters after the third S25 test (user, 2026-11-09). */
    @Test
    fun aLongSleeveTopIsCottonAndMediumWarmth() {
        viewModel.recognizePhoto(PHOTO)
        viewModel.update(ItemFormChange.SetGarment(Garment.LONG_SLEEVE))
        assertEquals("GREEN LONG_SLEEVE", form().name)
        assertEquals(Material.COTTON, form().material)
        assertEquals(Warmth.MEDIUM, form().warmth)
        assertEquals(Category.TOP, Garment.LONG_SLEEVE.category)
    }

    /** Shoes, footwear that is neither sneakers nor boots, are a type since the real wardrobe (user, 2026-11-24). */
    @Test
    fun shoesAreLeatherAndMediumWarmth() {
        nextSuggestion = ItemSuggestion(Garment.SNEAKERS, ItemColor.BLACK)
        viewModel.recognizePhoto(PHOTO)
        viewModel.update(ItemFormChange.SetGarment(Garment.SHOES))
        assertEquals("BLACK SHOES", form().name)
        assertEquals(Material.LEATHER, form().material)
        assertEquals(Warmth.MEDIUM, form().warmth)
        assertEquals(Category.FOOTWEAR, Garment.SHOES.category)
    }

    /** T62: the types added for the real wardrobe, picked by hand (docs/ENGINE.md section 17.1). */
    @Test
    fun theNewTypesStartWithTheirDefaults() {
        val expected = mapOf(
            Garment.TANK_TOP to Triple(Category.TOP, Material.COTTON, Warmth.LIGHT),
            Garment.POLO to Triple(Category.TOP, Material.COTTON, Warmth.LIGHT),
            Garment.FLANNEL_SHIRT to Triple(Category.TOP, Material.COTTON, Warmth.MEDIUM),
            Garment.TURTLENECK to Triple(Category.TOP, Material.COTTON, Warmth.MEDIUM),
            Garment.SWEATSHIRT to Triple(Category.TOP, Material.COTTON, Warmth.MEDIUM),
            Garment.HOODIE to Triple(Category.TOP, Material.COTTON, Warmth.WARM),
            Garment.FLEECE to Triple(Category.OUTERWEAR, Material.SYNTHETIC, Warmth.MEDIUM),
        )
        viewModel.recognizePhoto(PHOTO)
        expected.forEach { (garment, defaults) ->
            viewModel.update(ItemFormChange.SetGarment(garment))
            assertEquals(garment.name, defaults, Triple(garment.category, form().material, form().warmth))
        }
    }

    @Test
    fun saveRejectsAnItemWithoutAType() = runTest {
        nextSuggestion = ItemSuggestion(garment = null, color = ItemColor.NAVY)
        viewModel.recognizePhoto(PHOTO)
        viewModel.update(ItemFormChange.ToggleSeason(Season.SUMMER))
        assertNull(viewModel.save())
        assertTrue(form().showErrors)
        assertTrue(form().garmentError)
        // The name fills in once a type is picked, so its error would only add noise.
        assertTrue(!form().nameError)
        assertTrue(repository.items.first().isEmpty())
    }

    @Test
    fun anEmptySuggestionShowsNoHint() {
        nextSuggestion = ItemSuggestion(garment = null, color = null)
        viewModel.recognizePhoto(PHOTO)
        assertNull(form().suggestion)
    }

    @Test
    fun aSuggestedMaterialReplacesTheGarmentDefault() {
        nextSuggestion = ItemSuggestion(Garment.JACKET, ItemColor.BLUE, Material.DENIM)
        viewModel.recognizePhoto(PHOTO)
        assertEquals(Material.DENIM, form().material)
        assertTrue(!form().materialEditedByUser)
    }

    @Test
    fun changingTheColorKeepsASuggestedMaterial() {
        nextSuggestion = ItemSuggestion(Garment.JACKET, ItemColor.BLUE, Material.WOOL)
        viewModel.recognizePhoto(PHOTO)
        viewModel.update(ItemFormChange.SetColor(ItemColor.BLACK))
        assertEquals(Material.WOOL, form().material)
    }

    @Test
    fun theFormKeepsThePhoto() {
        viewModel.recognizePhoto(PHOTO)
        assertEquals(PHOTO, form().photo)
    }

    @Test
    fun theWarmthFollowsTheGarmentUntilTheUserPicksOne() {
        viewModel.recognizePhoto(PHOTO)
        assertEquals(Warmth.WARM, form().warmth)
        viewModel.update(ItemFormChange.SetGarment(Garment.T_SHIRT))
        assertEquals(Warmth.LIGHT, form().warmth)

        viewModel.update(ItemFormChange.SetWarmth(Warmth.MEDIUM))
        viewModel.update(ItemFormChange.SetGarment(Garment.COAT))
        assertEquals(Warmth.MEDIUM, form().warmth)
    }

    @Test
    fun aNewItemStartsWithRegularFit() {
        viewModel.recognizePhoto(PHOTO)
        assertEquals(Fit.REGULAR, form().fit)
    }

    @Test
    fun footwearIsSavedAsRegularFit() = runTest {
        viewModel.recognizePhoto(PHOTO)
        viewModel.update(ItemFormChange.SetFit(Fit.OVERSIZED))
        viewModel.update(ItemFormChange.SetGarment(Garment.BOOTS))
        viewModel.update(ItemFormChange.ToggleSeason(Season.WINTER))
        assertEquals(Fit.REGULAR, viewModel.save()?.fit)
    }

    @Test
    fun saveRejectsABlankNameAndShowsErrors() = runTest {
        viewModel.recognizePhoto(PHOTO)
        viewModel.update(ItemFormChange.SetName("   "))
        viewModel.update(ItemFormChange.ToggleSeason(Season.WINTER))
        assertNull(viewModel.save())
        assertTrue(form().showErrors)
        assertTrue(repository.items.first().isEmpty())
    }

    @Test
    fun saveRejectsAnItemWithoutSeasons() = runTest {
        viewModel.recognizePhoto(PHOTO)
        assertNull(viewModel.save())
        assertTrue(form().seasonsError)
    }

    @Test
    fun saveAddsTheItemWithATrimmedName() = runTest {
        viewModel.recognizePhoto(PHOTO)
        viewModel.update(ItemFormChange.SetName("  Green jumper "))
        viewModel.update(ItemFormChange.SetWarmth(Warmth.WARM))
        viewModel.update(ItemFormChange.SetMaterial(Material.SYNTHETIC))
        viewModel.update(ItemFormChange.SetFit(Fit.OVERSIZED))
        viewModel.update(ItemFormChange.ToggleSeason(Season.AUTUMN))
        viewModel.update(ItemFormChange.ToggleSeason(Season.WINTER))

        val saved = viewModel.save()

        assertEquals("new-id", saved?.id)
        assertEquals("Green jumper", saved?.name)
        assertEquals(setOf(Season.AUTUMN, Season.WINTER), saved?.seasons)
        assertEquals(Warmth.WARM, saved?.warmth)
        assertEquals(Material.SYNTHETIC, saved?.material)
        assertEquals(Fit.OVERSIZED, saved?.fit)
        assertEquals(PHOTO, saved?.photo)
        assertEquals(listOf(saved), repository.items.first())
    }

    private companion object {
        const val PHOTO = "green-sweater.jpg"
    }

    /** T54 of docs/ENGINE.md: the store check needs only a type, and saves nothing. */
    @Test
    fun tryingWithMyClothesNeedsOnlyAType() = runTest {
        nextSuggestion = ItemSuggestion(null, ItemColor.GREEN)
        val file = viewModel.startCamera()
        file.writeBytes(byteArrayOf(1, 2, 3))
        viewModel.cameraFinished(saved = true)
        assertNull(viewModel.itemToTry())

        viewModel.update(ItemFormChange.SetGarment(Garment.COAT))
        val item = checkNotNull(viewModel.itemToTry())
        assertEquals(Garment.COAT, item.garment)
        assertEquals(ItemColor.GREEN, item.color)
        assertEquals(Garment.COAT.defaultMaterial, item.material)
        assertEquals(Garment.COAT.defaultWarmth, item.warmth)
        assertEquals(file.name, item.photo)
        assertEquals(false, form().showErrors)
        assertEquals(emptyList<ClothingItem>(), repository.items.first())
    }
}
