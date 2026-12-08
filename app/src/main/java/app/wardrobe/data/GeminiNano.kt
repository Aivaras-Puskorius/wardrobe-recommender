package app.wardrobe.data

import android.graphics.Bitmap
import android.util.Log
import app.wardrobe.domain.model.ItemSuggestion
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Google's Gemini Nano, an AI model that some phones carry, asked through ML Kit's Prompt API. The picture stays on
 * the phone. Whatever goes wrong with it, the app's own models can still recognize the item, so nothing here throws.
 */
class GeminiNano {
    private val model by lazy { Generation.getClient() }

    /** Asks Google's AICore app to get the model ready, on a phone that supports it and doesn't have it yet. */
    suspend fun download() {
        orNull {
            val status = model.checkStatus()
            Log.d(TAG, "status $status, where ${FeatureStatus.AVAILABLE} is ready and ${FeatureStatus.UNAVAILABLE} unsupported")
            if (status == FeatureStatus.DOWNLOADABLE) model.download().collect { Log.d(TAG, "download: $it") }
        }
    }

    /**
     * What [picture] shows, or null when the phone has no Gemini Nano, Google's policy check refuses the picture, the
     * model stays busy or its answer makes no sense.
     */
    suspend fun describe(picture: Bitmap): ItemSuggestion? = orNull {
        withTimeoutOrNull(TIMEOUT_MILLIS) {
            if (model.checkStatus() == FeatureStatus.AVAILABLE) suggestionFromAnswer(ask(picture)) else null
        }
    }

    private suspend fun ask(picture: Bitmap): String {
        val request = generateContentRequest(ImagePart(picture), TextPart(NANO_PROMPT)) {
            // The likeliest answer, so the same picture gets the same one each time.
            temperature = 0f
            topK = 1
            maxOutputTokens = MAX_ANSWER_TOKENS
        }
        while (true) {
            try {
                return model.generateContent(request).candidates.firstOrNull()?.text.orEmpty().also { Log.d(TAG, it) }
            } catch (e: GenAiException) {
                // After many quick requests the phone answers "busy" for a second or so. The timeout ends the retries.
                if (e.errorCode != GenAiException.ErrorCode.BUSY) throw e
                delay(BUSY_WAIT_MILLIS)
            }
        }
    }

    private inline fun <T> orNull(block: () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Gemini Nano failed: ${e.message}")
        null
    }

    private companion object {
        const val TAG = "GeminiNano"

        /** An answer took 1 to 2 seconds on the S25, and at most 35 tokens. */
        const val TIMEOUT_MILLIS = 10_000L
        const val MAX_ANSWER_TOKENS = 200
        const val BUSY_WAIT_MILLIS = 1_000L
    }
}
