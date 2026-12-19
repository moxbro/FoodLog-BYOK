package de.mox.foodlog.data.sync

import android.app.Activity
import android.content.Context
import de.mox.foodlog.data.health.HealthSync
import de.mox.foodlog.data.repo.FoodRepository
import de.mox.foodlog.data.settings.SettingsRepository
import de.mox.foodlog.ui.today.AskHistory
import de.mox.foodlog.ui.today.BurnInfo
import de.mox.foodlog.util.BurnDay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/**
 * The store build has no cloud: everything stays on the device. This stand-in keeps the shared code
 * free of checks for the build variant; none of these calls does anything.
 */
@Suppress("UNUSED_PARAMETER")
class SyncManager(
    context: Context,
    foods: FoodRepository,
    settings: SettingsRepository,
    healthSync: HealthSync,
    scope: CoroutineScope,
    askHistory: AskHistory,
) {
    val state: StateFlow<SyncUiState> = MutableStateFlow(SyncUiState()).asStateFlow()

    fun init() = Unit
    suspend fun signIn(activity: Activity) = Unit
    suspend fun setUpPassphrase(passphrase: String) = Unit
    suspend fun unlock(passphrase: String) = Unit
    suspend fun resetCloud() = Unit
    fun signOut() = Unit
    fun syncNow() = Unit
    fun pushBurn(days: Map<LocalDate, BurnDay>, today: BurnInfo?) = Unit
}
