package de.mox.foodlog.data.pending

import android.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** An analysis request that has not come back yet; kept on disk so it survives a lost connection or a closed app. */
@Serializable
data class PendingAnalysis(
    val text: String,
    val photos: List<String>,
    val epochDay: Long,
    val minuteOfDay: Int,
    val mealAuto: Boolean,
    val meal: String,
    val createdAt: Long,
)

/** Single-slot store for the last unsent analysis (text and photo files stay where they are). */
class PendingStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _pending = MutableStateFlow(read())
    val pending: StateFlow<PendingAnalysis?> = _pending

    fun put(value: PendingAnalysis) {
        runCatching {
            val atomic = AtomicFile(file)
            val out = atomic.startWrite()
            try {
                out.write(json.encodeToString(PendingAnalysis.serializer(), value).toByteArray())
                atomic.finishWrite(out)
            } catch (e: Exception) {
                atomic.failWrite(out)
                throw e
            }
        }
        _pending.value = value
    }

    /** Forgets the request; [deletePhotos] also removes its photo files (not needed once they belong to a saved meal). */
    fun clear(deletePhotos: Boolean = false) {
        val old = _pending.value
        file.delete()
        _pending.value = null
        if (deletePhotos) old?.photos?.forEach { runCatching { File(it).delete() } }
    }

    private fun read(): PendingAnalysis? = runCatching {
        if (!file.exists()) return null
        val value = json.decodeFromString(PendingAnalysis.serializer(), file.readText())
        value.copy(photos = value.photos.filter { File(it).exists() })
            .takeIf { it.text.isNotBlank() || it.photos.isNotEmpty() }
    }.getOrNull()
}
