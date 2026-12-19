package de.mox.foodlog.ui.today

import android.content.Context
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** One message of a conversation: [fromUser] is the question, otherwise the AI's answer. */
@Serializable
data class AskMessage(val fromUser: Boolean, val text: String)

/** A conversation with the AI: the first question, its answer and any follow-ups. */
@Serializable
data class AskConversation(val id: Long, val messages: List<AskMessage>, val at: Long) {
    val title: String get() = messages.firstOrNull()?.text.orEmpty()
}

/** Old single question with its answer, from before conversations existed. */
@Serializable
private data class LegacyEntry(val question: String, val answer: String, val at: Long)

/** Wire format of the history in the cloud (encrypted, shared with the web page): same field names there. */
@Serializable
data class AskMsgWire(val u: Boolean, val t: String)

@Serializable
data class AskConvWire(val id: Long, val at: Long, val msgs: List<AskMsgWire>)

@Serializable
data class AskPayload(val convs: List<AskConvWire> = emptyList(), val clearedAt: Long = 0)

object AskMerge {
    /**
     * Union of both histories by conversation id, the newer version of a conversation wins, anything at or before the
     * last "clear history" of either side is dropped, and only the newest [AskHistory.MAX] stay.
     */
    fun merge(local: List<AskConversation>, localCleared: Long, remote: AskPayload): Pair<List<AskConversation>, Long> {
        val cleared = maxOf(localCleared, remote.clearedAt)
        val byId = HashMap<Long, AskConversation>()
        val remoteConvs = remote.convs.map { c -> AskConversation(c.id, c.msgs.map { AskMessage(it.u, it.t) }, c.at) }
        for (c in local + remoteConvs) {
            if (c.at <= cleared) continue
            val old = byId[c.id]
            if (old == null || c.at > old.at) byId[c.id] = c
        }
        return byId.values.sortedByDescending { it.at }.take(AskHistory.MAX) to cleared
    }

    fun toPayload(list: List<AskConversation>, cleared: Long) =
        AskPayload(list.map { c -> AskConvWire(c.id, c.at, c.messages.map { AskMsgWire(it.fromUser, it.text) }) }, cleared)
}

/** The last [MAX] conversations, kept on the device and shared with the other devices through the cloud sync. */
class AskHistory(context: Context) {
    private val prefs = context.getSharedPreferences("ask_history", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _conversations = MutableStateFlow(load())
    val conversations: StateFlow<List<AskConversation>> = _conversations.asStateFlow()

    private val _changed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emits after a change made on this device (not after one that came from the cloud). */
    val changed: SharedFlow<Unit> = _changed.asSharedFlow()

    private var cleared: Long = prefs.getLong(CLEARED_KEY, 0)

    fun load(): List<AskConversation> {
        prefs.getString(KEY, null)?.let { raw ->
            return runCatching { json.decodeFromString<List<AskConversation>>(raw) }.getOrDefault(emptyList())
        }
        // Earlier versions stored single questions under "entries"; each becomes a conversation of two messages.
        val legacy = runCatching { json.decodeFromString<List<LegacyEntry>>(prefs.getString(LEGACY_KEY, null) ?: "[]") }.getOrDefault(emptyList())
        return legacy.mapIndexed { i, e ->
            AskConversation(e.at + i, listOf(AskMessage(true, e.question), AskMessage(false, e.answer)), e.at)
        }.take(MAX)
    }

    private fun persist(list: List<AskConversation>) {
        prefs.edit().putString(KEY, json.encodeToString(list)).putLong(CLEARED_KEY, cleared).remove(LEGACY_KEY).apply()
        _conversations.value = list
    }

    /** Stores [conversation] (a new one or an updated older one) at the top of the list. */
    fun save(conversation: AskConversation): List<AskConversation> {
        val list = (listOf(conversation) + _conversations.value.filter { it.id != conversation.id }).take(MAX)
        persist(list)
        _changed.tryEmit(Unit)
        return list
    }

    /** Empties the history here and, through the sync, on every device. */
    fun clear() {
        cleared = System.currentTimeMillis()
        persist(emptyList())
        _changed.tryEmit(Unit)
    }

    fun payload(): AskPayload = AskMerge.toPayload(_conversations.value, cleared)

    /** Takes in what another device uploaded. */
    fun mergeRemote(remote: AskPayload) {
        val (list, clearedAt) = AskMerge.merge(_conversations.value, cleared, remote)
        cleared = clearedAt
        persist(list)
    }

    companion object {
        const val MAX = 10
        private const val KEY = "conversations"
        private const val CLEARED_KEY = "cleared_at"
        private const val LEGACY_KEY = "entries"
    }
}
