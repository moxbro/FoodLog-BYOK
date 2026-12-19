package de.mox.foodlog.data.repo

/** A meal handed from one add screen to the next so "log again" opens a new meal with the same items, on the chosen day and time. */
data class DuplicateDraft(
    val title: String,
    val items: List<DraftItem>,
    val date: java.time.LocalDate? = null,
    val time: java.time.LocalTime? = null,
)
