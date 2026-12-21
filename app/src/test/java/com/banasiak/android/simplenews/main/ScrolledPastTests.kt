package com.banasiak.android.simplenews.main

import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test

class ScrolledPastTests {
  @Test
  fun `scrolling down passes the items that left over the top`() {
    scrolledPast(listOf(1, 2, 3, 4), listOf(3, 4, 5)) shouldBeEqualTo listOf(1, 2)
  }

  @Test
  fun `scrolling up passes nothing`() {
    scrolledPast(listOf(3, 4, 5), listOf(1, 2, 3, 4)) shouldBeEqualTo emptyList()
  }

  @Test
  fun `articles added above the screen were never on it`() {
    // a refresh adds 0 above, and the list keeps 3 at the top of the screen
    scrolledPast(listOf(3, 4, 5), listOf(3, 4, 5)) shouldBeEqualTo emptyList()
  }

  @Test
  fun `an item that leaves from the bottom isn't passed`() {
    scrolledPast(listOf(1, 2, 3), listOf(2)) shouldBeEqualTo listOf(1)
  }

  @Test
  fun `a jump with nothing in common passes nothing`() {
    scrolledPast(listOf(1, 2), listOf(8, 9)) shouldBeEqualTo emptyList()
  }

  @Test
  fun `the tracker passes items only while the list is scrolling`() {
    val tracker = ScrollTracker<Int>()
    tracker.next(listOf(1, 2, 3), scrollInProgress = false) shouldBeEqualTo emptyList()
    tracker.next(listOf(2, 3, 4), scrollInProgress = true) shouldBeEqualTo listOf(1)
  }

  @Test
  fun `the tracker counts the frame drawn as a fling ends`() {
    val tracker = ScrollTracker<Int>()
    tracker.next(listOf(1, 2, 3), scrollInProgress = true)
    tracker.next(listOf(2, 3, 4), scrollInProgress = false) shouldBeEqualTo listOf(1)
  }

  @Test
  fun `hiding read articles shifts the list without passing the unread ones`() {
    // read 10 at the top, with read articles above it. Hiding them keeps the list at the same index, so 11 moves
    // above the screen
    val tracker = ScrollTracker<Int>()
    tracker.next(listOf(10, 11, 12, 13), scrollInProgress = false)
    tracker.next(listOf(12, 13, 14, 15), scrollInProgress = false) shouldBeEqualTo emptyList()
    tracker.next(listOf(13, 14, 15, 16), scrollInProgress = true) shouldBeEqualTo listOf(12)
  }
}