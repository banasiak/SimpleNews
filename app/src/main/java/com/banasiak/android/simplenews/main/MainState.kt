package com.banasiak.android.simplenews.main

import android.os.Parcelable
import com.banasiak.android.simplenews.data.ArticleId
import com.banasiak.android.simplenews.feeds.FeedsStart
import kotlinx.parcelize.IgnoredOnParcel
import kotlinx.parcelize.Parcelize

@Parcelize
data class MainState(
  // null shows every folder
  val folder: String? = null,
  // opened since the list was last cleared out, so they stay in it while read articles are hidden
  val opened: Set<ArticleId> = emptySet(),
  // marked unread by hand, so scrolling past them doesn't mark them read again
  val keptUnread: Set<ArticleId> = emptySet(),
  // scrolled past while read articles are hidden, kept like opened ones. Not saved, because it can grow to thousands,
  // and after process death these are read in the database like any other
  @IgnoredOnParcel val passed: Set<ArticleId> = emptySet(),
  @IgnoredOnParcel val loading: Boolean = true,
  @IgnoredOnParcel val refreshing: Boolean = false,
  // the feeds in the folder on screen
  @IgnoredOnParcel val feedCount: Int = 0,
  @IgnoredOnParcel val folders: List<String> = emptyList(),
  @IgnoredOnParcel val days: List<DaySection> = emptyList(),
  @IgnoredOnParcel val hideRead: Boolean = false,
  @IgnoredOnParcel val markReadOnScroll: Boolean = false,
  // true if the list is empty only because every article in it was read
  @IgnoredOnParcel val caughtUp: Boolean = false
) : Parcelable {
  val hasUnread: Boolean get() = days.any { section -> section.articles.any { !it.read } }

  override fun toString(): String =
    "MainState(folder=$folder, opened=${opened.size}, passed=${passed.size}, keptUnread=${keptUnread.size}, loading=$loading, " +
      "refreshing=$refreshing, feedCount=$feedCount, folders=${folders.size}, articles=${days.sumOf { it.articles.size }}, " +
      "hideRead=$hideRead, markReadOnScroll=$markReadOnScroll, caughtUp=$caughtUp)"
}

enum class Day { TODAY, YESTERDAY }

data class DaySection(val day: Day, val articles: List<ArticleCard>)

data class ArticleCard(
  val id: ArticleId,
  val feedName: String,
  val logoUrl: String?,
  val title: String,
  val summary: String?,
  val link: String,
  val imageUrl: String?,
  val publishedAt: Long,
  val read: Boolean
)

sealed class MainAction {
  data object Resume : MainAction()

  data object Refresh : MainAction()

  data class SelectFolder(val folder: String?) : MainAction()

  data class OpenArticle(val article: ArticleCard) : MainAction()

  data class ToggleRead(val article: ArticleCard) : MainAction()

  data class ScrolledPast(val ids: List<ArticleId>) : MainAction()

  data object ToggleHideRead : MainAction()

  data object MarkAllRead : MainAction()

  data class UndoMarkAllRead(val ids: List<ArticleId>) : MainAction()

  data object TapSettings : MainAction()

  data object TapAddFeed : MainAction()

  data object TapImport : MainAction()
}

sealed class MainEffect {
  data class OpenUrl(val url: String) : MainEffect()

  data class ShowMarkedRead(val ids: List<ArticleId>) : MainEffect()

  data object ShowRefreshFailed : MainEffect()

  data object ToSettings : MainEffect()

  data class ToFeeds(val start: FeedsStart) : MainEffect()
}