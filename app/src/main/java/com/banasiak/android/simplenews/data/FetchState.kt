package com.banasiak.android.simplenews.data

import androidx.room3.Entity
import androidx.room3.PrimaryKey

/**
 * What the last fetch of a feed left behind. It lives beside the articles rather than in [Feed],
 * because a backup restores feeds without articles. If it restored the ETag too, the server would
 * answer "not modified" and the list would stay empty.
 */
@Entity(tableName = "fetch_states")
data class FetchState(
  @PrimaryKey val feedId: Long,
  val etag: String? = null,
  val lastModified: String? = null,
  val error: FetchError? = null,
  val feedImageUrl: String? = null,
  val logoUrl: String? = null,
  val logoCheckedAt: Long? = null,
  // when the feed last took too long to read, in milliseconds
  val slowAt: Long? = null
)

/** The logo to show: the website's own, or else the image that the feed names. */
val FetchState.logo: String? get() = logoUrl ?: feedImageUrl

enum class FetchError { OFFLINE, NOT_FOUND, SERVER, TOO_LARGE, NOT_A_FEED, TOO_SLOW }