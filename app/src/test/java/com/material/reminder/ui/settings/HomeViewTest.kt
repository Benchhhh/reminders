package com.material.reminder.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeViewTest {

    @Test
    fun picksTheSectionWithMost() {
        assertEquals(HomeView.Today, homeCandidate(3, 1, 2))
        assertEquals(HomeView.Upcoming, homeCandidate(1, 4, 2))
        assertEquals(HomeView.Todo, homeCandidate(2, 1, 5))
    }

    @Test
    fun tiesFavorTheEarlierSection() {
        // Stable precedence Today > Upcoming > To Do keeps the pick from flapping
        // between equal buckets, and an all-empty home parked on Today.
        assertEquals(HomeView.Today, homeCandidate(0, 0, 0))
        assertEquals(HomeView.Today, homeCandidate(2, 2, 1))
        assertEquals(HomeView.Upcoming, homeCandidate(0, 2, 2))
    }
}
