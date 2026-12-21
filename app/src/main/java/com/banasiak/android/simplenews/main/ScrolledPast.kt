package com.banasiak.android.simplenews.main

/**
 * Follows the keys of the visible items, top to bottom, one frame at a time, and reports the ones the user scrolled
 * past. A frame drawn while nothing is scrolling passes nothing, except the first one after a scroll, which can be
 * the last frame of a fling. Any other such frame shows a change to the list, such as read articles being hidden, and
 * the list can shift under the screen without the user reading past anything.
 */
class ScrollTracker<K> {
  private var before = emptyList<K>()
  private var scrolling = false

  /** Returns the keys that left over the top since the last frame. */
  fun next(after: List<K>, scrollInProgress: Boolean): List<K> {
    // the last frame of a fling is drawn after the scroll has ended
    val passed = if (scrollInProgress || scrolling) scrolledPast(before, after) else emptyList()
    before = after
    scrolling = scrollInProgress
    return passed
  }
}

/**
 * Returns the keys in [before] that left the screen over its top edge by the time [after] was drawn. Both lists hold
 * the keys of the visible items, top to bottom.
 *
 * Only an item that was on screen can count, so articles that a refresh adds above the screen aren't passed. A jump
 * that keeps nothing on screen passes nothing, because the user couldn't have read along with it.
 */
fun <K> scrolledPast(before: List<K>, after: List<K>): List<K> {
  val anchor = after.firstOrNull { it in before } ?: return emptyList()
  val shown = after.toSet()
  return before.takeWhile { it != anchor }.filter { it !in shown }
}