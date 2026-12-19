package de.mox.foodlog.data.health

import de.mox.foodlog.data.repo.FoodRepository
import de.mox.foodlog.data.settings.SettingsRepository

/** Pushes saved entries to Health Connect when the user enabled it and granted access. */
class HealthSync(
    private val gateway: HealthGateway,
    private val repository: FoodRepository,
    private val settings: SettingsRepository,
) {
    private suspend fun canWrite(): Boolean =
        settings.current().syncHealth &&
            gateway.status() == HealthStatus.AVAILABLE &&
            gateway.grantedPermissions().containsAll(gateway.writePermissions)

    suspend fun push(entryId: Long) {
        if (!canWrite()) return
        val entry = repository.get(entryId)?.entry ?: return
        runCatching { gateway.upsert(entry, settings.current().hiddenNutrients) }
            .onSuccess { repository.markSynced(entryId, System.currentTimeMillis()) }
    }

    suspend fun remove(entryId: Long) {
        if (!canWrite()) return
        runCatching { gateway.delete(entryId) }
    }

    /** Retries everything that is not yet in Health Connect; returns how many were written. */
    suspend fun pushPending(): Int {
        if (!canWrite()) return 0
        var written = 0
        for (entry in repository.unsynced()) {
            runCatching { gateway.upsert(entry, settings.current().hiddenNutrients) }.onSuccess {
                repository.markSynced(entry.id, System.currentTimeMillis())
                written++
            }
        }
        return written
    }
}
