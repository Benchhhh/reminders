package com.material.reminder.data

/** Which section the manual "Clear lists" action (Settings → General) empties.
 *  Stored nowhere — a one-shot action, so entry names carry no persistence contract. */
enum class ClearScope(val label: String) {
    COMPLETED("Completed"),
    DELETED("Deleted"),
    BOTH("Both"),
}
