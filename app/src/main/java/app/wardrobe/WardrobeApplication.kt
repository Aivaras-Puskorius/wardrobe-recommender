package app.wardrobe

import android.app.Application
import app.wardrobe.data.MlKitRecognizer
import app.wardrobe.data.OpenMeteoWeather
import app.wardrobe.data.PhotoStore
import app.wardrobe.data.RoomRatingRepository
import app.wardrobe.data.RoomWardrobeRepository
import app.wardrobe.data.ThemeSetting
import app.wardrobe.data.WardrobeDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class WardrobeApplication : Application() {
    private val recognizer by lazy { MlKitRecognizer(this) }

    /** For work that outlives any screen. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val container: AppContainer by lazy {
        val database = WardrobeDatabase.build(this)
        AppContainer(
            wardrobeRepository = RoomWardrobeRepository(database.items()),
            recognizer = recognizer,
            photoStore = PhotoStore(filesDir),
            weather = OpenMeteoWeather(getSharedPreferences("weather", MODE_PRIVATE), scope),
            ratingRepository = RoomRatingRepository(database.ratings(), getSharedPreferences("taste", MODE_PRIVATE)),
            theme = ThemeSetting(getSharedPreferences("settings", MODE_PRIVATE)),
        )
    }

    override fun onCreate() {
        super.onCreate()
        scope.launch { recognizer.requestModelDownload() }
        val startedAt = System.currentTimeMillis()
        // Photos of deleted items and discarded adds. A delete can still be undone while the app runs, so
        // the files wait for the next start.
        scope.launch {
            val used = container.wardrobeRepository.items.first().mapNotNull { it.photo }.toSet()
            container.photoStore.deleteUnused(used, olderThan = startedAt)
        }
        scope.launch { container.weather.refresh() }
    }
}
