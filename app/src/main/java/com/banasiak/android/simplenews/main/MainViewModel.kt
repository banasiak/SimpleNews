package com.banasiak.android.simplenews.main

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.banasiak.android.simplenews.common.DefaultDispatcher
import com.banasiak.android.simplenews.common.startOfYesterday
import com.banasiak.android.simplenews.data.Article
import com.banasiak.android.simplenews.data.ArticleId
import com.banasiak.android.simplenews.data.Feed
import com.banasiak.android.simplenews.data.FeedRepository
import com.banasiak.android.simplenews.data.FetchState
import com.banasiak.android.simplenews.data.SettingsStore
import com.banasiak.android.simplenews.data.folders
import com.banasiak.android.simplenews.data.id
import com.banasiak.android.simplenews.data.logo
import com.banasiak.android.simplenews.extensions.restore
import com.banasiak.android.simplenews.extensions.save
import com.banasiak.android.simplenews.feeds.FeedsStart
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MainViewModel @Inject constructor(
  private val savedState: SavedStateHandle,
  private val repository: FeedRepository,
  private val settings: SettingsStore,
  private val clock: Clock,
  @param:DefaultDispatcher private val dispatcher: CoroutineDispatcher
) : ViewModel() {
  private var state = savedState.restore() ?: MainState()
    private set(value) {
      if (field.folder != value.folder || field.opened != value.opened || field.keptUnread != value.keptUnread) savedState.save(value)
      field = value
      Timber.d("emitState(): $value")
      _stateFlow.tryEmit(value)
    }

  private val _stateFlow = MutableStateFlow(state)
  val stateFlow = _stateFlow.asStateFlow()

  private val _effectFlow = MutableSharedFlow<MainEffect>(extraBufferCapacity = 1)
  val effectFlow = _effectFlow.asSharedFlow()

  private val windowStart = MutableStateFlow(clock.startOfYesterday())
  private val folder = MutableStateFlow(state.folder)
  private val kept = MutableStateFlow(state.opened)

  init {
    viewModelScope.launch {
      val articles =
        windowStart
          .flatMapLatest { start -> repository.articlesSince(start).map { ArticleWindow(start, it) } }
          .heldDuring(repository.refreshing)
      combine(
        articles,
        repository.feeds,
        repository.fetchStates,
        folder,
        combine(settings.hideRead, kept, ::Pair)
      ) { (start, articles), feeds, fetchStates, folder, (hideRead, kept) ->
        val folders = feeds.folders()
        // a folder disappears when its last feed is removed
        val selected = folder?.takeIf { it in folders }
        val all = days(start, articles, feeds, fetchStates, selected)
        val days = if (hideRead) all.unreadOr(kept) else all
        Content(
          selected,
          folders,
          feeds.count { selected == null || it.folder == selected },
          days,
          hideRead,
          caughtUp =
            days.isEmpty() && all.isNotEmpty()
        )
      }.flowOn(dispatcher).collect { content ->
        state =
          state.copy(
            folder = content.folder,
            loading = false,
            feedCount = content.feedCount,
            folders = content.folders,
            days = content.days,
            hideRead = content.hideRead,
            caughtUp = content.caughtUp
          )
      }
    }
    viewModelScope.launch {
      repository.refreshing.collect { state = state.copy(refreshing = it) }
    }
    viewModelScope.launch {
      settings.markReadOnScroll.collect { state = state.copy(markReadOnScroll = it) }
    }
  }

  fun postAction(action: MainAction) {
    Timber.d("postAction(): ${action.javaClass.simpleName}")
    when (action) {
      // the day, or the phone's time zone, may have changed while the app was in the background
      MainAction.Resume -> {
        windowStart.value = clock.startOfYesterday()
      }
      MainAction.Refresh -> {
        refresh()
      }
      is MainAction.SelectFolder -> {
        folder.value = action.folder
        clearKept()
      }
      is MainAction.OpenArticle -> {
        _effectFlow.tryEmit(MainEffect.OpenUrl(action.article.link))
        val id = action.article.id
        state = state.copy(keptUnread = state.keptUnread - id)
        setKept(state.opened + id, state.passed)
        setRead(listOf(id), true)
      }
      is MainAction.ToggleRead -> {
        val id = action.article.id
        val read = !action.article.read
        state = state.copy(keptUnread = if (read) state.keptUnread - id else state.keptUnread + id)
        setKept(state.opened - id, state.passed - id)
        setRead(listOf(id), read)
      }
      is MainAction.ScrolledPast -> {
        markScrolledPast(action.ids)
      }
      MainAction.ToggleHideRead -> {
        clearKept()
        viewModelScope.launch { settings.setHideRead(!state.hideRead) }
      }
      MainAction.MarkAllRead -> {
        markAllRead()
      }
      is MainAction.UndoMarkAllRead -> {
        setRead(action.ids, false)
      }
      MainAction.TapSettings -> {
        _effectFlow.tryEmit(MainEffect.ToSettings)
      }
      MainAction.TapAddFeed -> {
        _effectFlow.tryEmit(MainEffect.ToFeeds(FeedsStart.ADD))
      }
      MainAction.TapImport -> {
        _effectFlow.tryEmit(MainEffect.ToFeeds(FeedsStart.IMPORT))
      }
    }
  }

  private fun refresh() {
    clearKept()
    windowStart.value = clock.startOfYesterday()
    viewModelScope.launch {
      if (!repository.refreshWithLogos()) _effectFlow.tryEmit(MainEffect.ShowRefreshFailed)
    }
  }

  private fun clearKept() {
    setKept(emptySet(), emptySet())
  }

  private fun setKept(opened: Set<ArticleId>, passed: Set<ArticleId>) {
    state = state.copy(opened = opened, passed = passed)
    kept.value = opened + passed
  }

  private fun setRead(ids: List<ArticleId>, read: Boolean) {
    viewModelScope.launch { repository.setRead(ids, read) }
  }

  private fun markAllRead() {
    val unread = state.days.flatMap { it.articles }.filter { !it.read }.map { it.id }
    if (unread.isEmpty()) return
    clearKept()
    setRead(unread, true)
    _effectFlow.tryEmit(MainEffect.ShowMarkedRead(unread))
  }

  private fun markScrolledPast(ids: List<ArticleId>) {
    if (!state.markReadOnScroll) return
    val scrolled = ids.toSet()
    // the list may have changed since it was drawn, so only articles still in it count
    val unread =
      state.days.flatMap { it.articles }.filter { it.id in scrolled && !it.read && it.id !in state.keptUnread }.map { it.id }
    if (unread.isEmpty()) return
    // keeping them only matters while read articles are hidden
    if (state.hideRead) setKept(state.opened, state.passed + unread)
    setRead(unread, true)
  }

  private fun days(
    start: Instant,
    articles: List<Article>,
    feeds: List<Feed>,
    fetchStates: Map<Long, FetchState>,
    folder: String?
  ): List<DaySection> {
    val shown = feeds.filter { folder == null || it.folder == folder }.associateBy { it.id }
    val cards =
      articles.mapNotNull { article ->
        val feed = shown[article.feedId] ?: return@mapNotNull null
        ArticleCard(
          id = article.id,
          feedName = feed.title,
          logoUrl = fetchStates[feed.id]?.logo,
          title = article.title,
          summary = article.summary,
          link = article.link,
          imageUrl = article.imageUrl,
          publishedAt = article.publishedAt,
          read = article.read
        )
      }
    val today = start.plus(Duration.ofHours(12)).atZone(clock.zone).toLocalDate().plusDays(1).atStartOfDay(clock.zone).toInstant()
    val (todays, yesterdays) = cards.partition { it.publishedAt >= today.toEpochMilli() }
    return listOf(DaySection(Day.TODAY, todays), DaySection(Day.YESTERDAY, yesterdays)).filter { it.articles.isNotEmpty() }
  }

  private fun List<DaySection>.unreadOr(kept: Set<ArticleId>): List<DaySection> =
    map { section -> section.copy(articles = section.articles.filter { !it.read || it.id in kept }) }.filter { it.articles.isNotEmpty() }

  private data class Content(
    val folder: String?,
    val folders: List<String>,
    val feedCount: Int,
    val days: List<DaySection>,
    val hideRead: Boolean,
    val caughtUp: Boolean
  )
}