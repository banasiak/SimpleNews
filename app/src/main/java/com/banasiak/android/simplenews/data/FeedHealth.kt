package com.banasiak.android.simplenews.data

/**
 * The feeds that failed at their last update, by ID. [offline] is true if every feed failed to
 * connect, which says more about the phone than about the feeds, so [errors] is then empty.
 */
data class FeedHealth(val offline: Boolean, val errors: Map<Long, FetchError>)

fun feedHealth(feeds: List<Feed>, states: Map<Long, FetchState>): FeedHealth {
  val errors = feeds.mapNotNull { feed -> states[feed.id]?.error?.let { feed.id to it } }.toMap()
  val offline = feeds.isNotEmpty() && errors.size == feeds.size && errors.values.all { it == FetchError.OFFLINE }
  return FeedHealth(offline, if (offline) emptyMap() else errors)
}