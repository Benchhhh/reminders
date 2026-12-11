package com.material.reminder.ui.settings

/**
 * Look of the "Today" reminder bar. Persisted by enum name in shared prefs, so renaming
 * a constant is effectively a data migration — keep these names stable.
 */
enum class BarStyle(val label: String) {
    /** M3 Expressive wavy bar; its offset animation runs every frame. */
    Wavy("Wavy"),

    /** Plain determinate line; redraws only when progress changes. */
    Line("Line"),

    /** No bar at all. */
    Off("Off"),
}
