package de.mox.foodlog.data.sync

enum class SyncError { CANCELLED, NO_ACCOUNT, SIGN_IN_FAILED, WRONG_PASSPHRASE, NETWORK, GENERIC }

data class SyncUiState(
    val email: String? = null,
    val hasKey: Boolean = false,
    /** null = still checking whether the cloud already has encryption set up for this account. */
    val cloudHasCrypto: Boolean? = null,
    val busy: Boolean = false,
    val lastSync: Long? = null,
    val error: SyncError? = null,
)
