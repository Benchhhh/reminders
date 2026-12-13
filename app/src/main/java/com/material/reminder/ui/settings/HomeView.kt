package com.material.reminder.ui.settings

/**
 * Home screen section mode (Settings ▸ General). [Adaptive] lets Home switch between
 * the Today (due today, overdue folded in), Upcoming (scheduled from tomorrow on) and
 * To Do (no date/time) sections, always showing whichever has the most pending
 * reminders; picking one of the other values pins Home to that section. Stored in
 * prefs by enum name — keep entry names stable (same rule as BarStyle).
 */
enum class HomeView(val label: String) {
    Adaptive("Adaptive"),
    Today("Today"),
    Upcoming("Upcoming"),
    Todo("To Do"),
}

/**
 * The section holding the most pending reminders. Ties resolve in the order
 * Today, Upcoming, To Do — fixed precedence keeps the pick stable (and an all-empty
 * Home lands on Today, where it has always been).
 */
fun homeCandidate(todayCount: Int, upcomingCount: Int, todoCount: Int): HomeView = when {
    todayCount >= upcomingCount && todayCount >= todoCount -> HomeView.Today
    upcomingCount >= todoCount -> HomeView.Upcoming
    else -> HomeView.Todo
}
