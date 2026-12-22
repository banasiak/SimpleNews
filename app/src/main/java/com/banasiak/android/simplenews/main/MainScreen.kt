package com.banasiak.android.simplenews.main

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.banasiak.android.simplenews.R
import com.banasiak.android.simplenews.data.ArticleId
import com.banasiak.android.simplenews.extensions.openInCustomTab
import com.banasiak.android.simplenews.feeds.FeedsStart
import com.banasiak.android.simplenews.ui.Centered
import com.banasiak.android.simplenews.ui.CollapsingTopBar
import com.banasiak.android.simplenews.ui.FeedLogo
import com.banasiak.android.simplenews.ui.Message
import com.banasiak.android.simplenews.ui.NoFeeds
import com.banasiak.android.simplenews.ui.ResumeEffect
import com.banasiak.android.simplenews.ui.showUndo
import com.banasiak.android.simplenews.ui.theme.AppTheme
import com.banasiak.android.simplenews.ui.theme.Dimen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

private const val READ_ALPHA = 0.5f
private const val HEADLINE_LINES = 3

// how many items down the list has to be before the scroll-to-top button shows
private const val SCROLL_TO_TOP_AFTER = 3

// between Material's small and regular buttons, so it covers less of the card beneath it
private val SCROLL_TO_TOP_SIZE = 48.dp

@Composable
fun MainScreen(viewModel: MainViewModel, onSettings: () -> Unit, onFeeds: (FeedsStart) -> Unit) {
  val state by viewModel.stateFlow.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val resources = LocalResources.current
  val snackbars = remember { SnackbarHostState() }

  ResumeEffect(viewModel) { viewModel.postAction(MainAction.Resume) }
  LaunchedEffect(viewModel) {
    viewModel.effectFlow.collect { effect ->
      when (effect) {
        is MainEffect.OpenUrl -> {
          if (!context.openInCustomTab(effect.url)) {
            launch { snackbars.showSnackbar(resources.getString(R.string.no_browser)) }
          }
        }
        is MainEffect.ShowMarkedRead -> {
          launch {
            val message = resources.getQuantityString(R.plurals.marked_read, effect.ids.size, effect.ids.size)
            if (snackbars.showUndo(
                message,
                resources.getString(R.string.undo)
              )
            ) {
              viewModel.postAction(MainAction.UndoMarkAllRead(effect.ids))
            }
          }
        }
        MainEffect.ShowRefreshFailed -> {
          launch { snackbars.showSnackbar(resources.getString(R.string.refresh_failed)) }
        }
        MainEffect.ToSettings -> {
          onSettings()
        }
        is MainEffect.ToFeeds -> {
          onFeeds(effect.start)
        }
      }
    }
  }
  MainView(state, snackbars, viewModel::postAction)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MainView(
  state: MainState,
  snackbars: SnackbarHostState = remember { SnackbarHostState() },
  postAction: (MainAction) -> Unit = { }
) {
  val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
  val listState = rememberLazyListState()
  val scope = rememberCoroutineScope()
  // the date of the newest article that has been on screen
  var newestSeen by rememberSaveable { mutableLongStateOf(0) }
  val newCount = remember(state.days, newestSeen) { newArticleCount(state.days, newestSeen) }
  Scaffold(
    modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
    topBar = {
      CollapsingTopBar(
        title = stringResource(R.string.app_name),
        scrollBehavior = scrollBehavior,
        actions = {
          IconButton(onClick = { postAction(MainAction.ToggleHideRead) }) {
            Icon(
              painterResource(if (state.hideRead) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
              stringResource(if (state.hideRead) R.string.show_read else R.string.hide_read)
            )
          }
          IconButton(onClick = { postAction(MainAction.MarkAllRead) }, enabled = state.hasUnread) {
            Icon(painterResource(R.drawable.ic_done_all), stringResource(R.string.mark_all_read))
          }
          IconButton(onClick = { postAction(MainAction.TapSettings) }) {
            Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
          }
        },
        below = { if (state.folders.isNotEmpty()) FolderChips(state.folders, state.folder, postAction) }
      )
    },
    snackbarHost = { SnackbarHost(snackbars) },
    floatingActionButtonPosition = FabPosition.Center,
    floatingActionButton = {
      val announcing = rememberAnnouncing(newCount, listState)
      // with the bar, which comes back on any scroll up, so it's out of the way while reading
      val show by remember(newCount, announcing) {
        derivedStateOf {
          listState.firstVisibleItemIndex >= (if (newCount > 0) 1 else SCROLL_TO_TOP_AFTER) &&
            (announcing || scrollBehavior.state.collapsedFraction == 0f)
        }
      }
      AnimatedVisibility(
        show,
        // twice its height, so it clears the gesture bar and leaves the screen completely
        enter = slideInVertically { it * 2 },
        exit = slideOutVertically { it * 2 }
      ) {
        FloatingActionButton(
          modifier = Modifier.height(SCROLL_TO_TOP_SIZE).widthIn(min = SCROLL_TO_TOP_SIZE),
          onClick = {
            scope.launch {
              scrollBehavior.state.heightOffset = 0f
              listState.animateScrollToItem(0)
            }
          }
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(Dimen.small),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = if (newCount > 0) Dimen.medium else Dimen.none)
          ) {
            Icon(painterResource(R.drawable.ic_arrow_upward), stringResource(R.string.scroll_to_top))
            if (newCount > 0) Text(pluralStringResource(R.plurals.new_articles, newCount, newCount))
          }
        }
      }
    }
  ) { padding ->
    Column(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
      when {
        state.loading -> {
          Centered { CircularProgressIndicator() }
        }
        state.feedCount == 0 -> {
          NoFeeds(onAdd = { postAction(MainAction.TapAddFeed) }, onImport = { postAction(MainAction.TapImport) })
        }
        else -> {
          val pullState = rememberPullToRefreshState()
          ThresholdHaptic(pullState, state.refreshing)
          PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = { postAction(MainAction.Refresh) },
            state = pullState,
            indicator = { PullToRefreshDefaults.LoadingIndicator(pullState, state.refreshing, Modifier.align(Alignment.TopCenter)) },
            modifier = Modifier.fillMaxSize()
          ) {
            ArticleList(state, listState, padding.calculateBottomPadding(), { newestSeen = maxOf(newestSeen, it) }, postAction)
          }
        }
      }
    }
  }
}

/** Taps once when a pull goes far enough to refresh. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThresholdHaptic(pullState: PullToRefreshState, refreshing: Boolean) {
  val haptics = LocalHapticFeedback.current
  val isRefreshing by rememberUpdatedState(refreshing)
  LaunchedEffect(pullState) {
    // only as a finger drags past the threshold, which moves the indicator without animating it.
    // The indicator also sits at the threshold during a refresh, gets there by animating when a
    // refresh starts with no pull, and comes back there when its saved position is restored. The
    // three values are read together, so a refresh that ends just as the animation lands can't
    // count. Material refreshes only past the threshold, not at it
    snapshotFlow { pullState.distanceFraction > 1f && !pullState.isAnimating && !isRefreshing }
      .distinctUntilChanged()
      .drop(1)
      .filter { it }
      .collect { haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }
  }
}

/** Returns true from the time new articles arrive above the screen until the user next scrolls down. */
@Composable
private fun rememberAnnouncing(newCount: Int, listState: LazyListState): Boolean {
  var announcing by remember { mutableStateOf(false) }
  LaunchedEffect(newCount) {
    announcing = newCount > 0
    if (!announcing) return@LaunchedEffect
    // articles can arrive during a scroll, which mustn't hide the button before it's seen
    snapshotFlow { listState.isScrollInProgress }.first { !it }
    snapshotFlow { listState.isScrollInProgress && listState.lastScrolledForward }.first { it }
    announcing = false
  }
  return announcing
}

@Composable
private fun FolderChips(folders: List<String>, selected: String?, postAction: (MainAction) -> Unit) {
  LazyRow(
    horizontalArrangement = Arrangement.spacedBy(Dimen.small),
    contentPadding = PaddingValues(horizontal = Dimen.medium)
  ) {
    item {
      FilterChip(
        selected = selected == null,
        onClick = { postAction(MainAction.SelectFolder(null)) },
        label = { Text(stringResource(R.string.all_folders)) }
      )
    }
    items(folders) { folder ->
      FilterChip(
        selected = folder == selected,
        onClick = { postAction(MainAction.SelectFolder(folder)) },
        label = { Text(folder) }
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArticleList(
  state: MainState,
  listState: LazyListState,
  bottomPadding: Dp,
  onSeen: (Long) -> Unit,
  postAction: (MainAction) -> Unit
) {
  val context = LocalContext.current
  val timeFormat = remember(context) { DateFormat.getTimeFormat(context) }
  val hourFormat = remember(context) { hourFormat(context) }
  val pinned by remember(listState) {
    derivedStateOf {
      pinnedDay(listState.layoutInfo.visibleItemsInfo, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
    }
  }
  val cards = remember(state.days) { state.days.flatMap { it.articles }.associateBy { it.id } }
  val restoring = rememberRestoredPosition(state.days, listState, cards)
  // a restore jumps the list, which mustn't count as reading past what it skips
  if (state.markReadOnScroll && !restoring) MarkReadOnScroll(listState, postAction)
  if (!restoring) TrackNewestSeen(listState, cards, onSeen)
  var shownFolder by remember { mutableStateOf(state.folder) }
  LaunchedEffect(state.folder) {
    if (shownFolder != state.folder) {
      shownFolder = state.folder
      listState.scrollToItem(0)
    }
  }

  LazyColumn(
    state = listState,
    modifier = Modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(Dimen.small),
    contentPadding = PaddingValues(start = Dimen.medium, end = Dimen.medium, bottom = bottomPadding + Dimen.medium)
  ) {
    if (state.days.isEmpty()) {
      item {
        Box(Modifier.fillParentMaxSize()) {
          Centered {
            if (state.caughtUp) {
              Message(stringResource(R.string.caught_up))
            } else {
              // likely with only a few feeds, such as the blog a new install starts with
              Message(pluralStringResource(R.plurals.no_articles, state.feedCount, state.feedCount))
              Button(onClick = { postAction(MainAction.TapAddFeed) }) { Text(stringResource(R.string.add_feed)) }
            }
          }
        }
      }
    }
    state.days.forEach { section ->
      stickyHeader(key = section.day.name, contentType = DAY_TYPE) {
        val hour = pinned?.takeIf { it.headerKey == section.day.name }?.let { cards[it.articleKey]?.publishedAt }
        DayHeader(section.day, hour?.let { hourFormat.format(startOfHour(it)) })
      }
      items(section.articles, key = { it.id }, contentType = { ARTICLE_TYPE }) { article ->
        val time = remember(timeFormat, article.publishedAt) { timeFormat.format(Date(article.publishedAt)) }
        ArticleItem(article, time, postAction, if (state.hideRead) Modifier.animateItem() else Modifier)
      }
    }
  }
}

/**
 * Saves the article at the top of the list, and scrolls back to it once the list has loaded after Android ends the
 * app. The list's own saved position is an index, which points at another article once read ones are hidden. Returns
 * true until the list is back.
 */
@Composable
private fun rememberRestoredPosition(days: List<DaySection>, listState: LazyListState, cards: Map<ArticleId, ArticleCard>): Boolean {
  var anchor by rememberSaveable { mutableStateOf<ListAnchor?>(null) }
  // read without observing it, so the first anchor saved while scrolling doesn't rebuild the list
  var restoring by remember { mutableStateOf(Snapshot.withoutReadObservation { anchor } != null) }
  val latestCards by rememberUpdatedState(cards)
  LaunchedEffect(restoring) {
    if (!restoring) return@LaunchedEffect
    snapshotFlow { listState.layoutInfo.visibleItemsInfo }.first { it.isNotEmpty() }
    val saved = anchor
    // already on screen after a return from another screen or a rotation, where moving it would only nudge the list.
    // A list with nothing in it ends the restore too, or the anchor would jump the list when articles next arrive
    if (saved != null && listState.layoutInfo.visibleItemsInfo.none { it.key == saved.id }) {
      anchorPosition(days, saved)?.let { (index, offset) -> listState.scrollToItem(index, offset) }
    }
    restoring = false
  }
  LaunchedEffect(listState, restoring) {
    if (restoring) return@LaunchedEffect
    snapshotFlow {
      listAnchor(
        listState.layoutInfo.visibleItemsInfo,
        listState.firstVisibleItemIndex,
        listState.firstVisibleItemScrollOffset,
        latestCards
      )
    }.collect { anchor = it }
  }
  return restoring
}

@Composable
private fun MarkReadOnScroll(listState: LazyListState, postAction: (MainAction) -> Unit) {
  LaunchedEffect(listState) {
    val tracker = ScrollTracker<ArticleId>()
    snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? ArticleId } to listState.isScrollInProgress }
      .distinctUntilChanged()
      .collect { (visible, scrolling) ->
        val passed = tracker.next(visible, scrolling)
        if (passed.isNotEmpty()) postAction(MainAction.ScrolledPast(passed))
      }
  }
}

@Composable
private fun TrackNewestSeen(listState: LazyListState, cards: Map<ArticleId, ArticleCard>, onSeen: (Long) -> Unit) {
  val latestCards by rememberUpdatedState(cards)
  val currentOnSeen by rememberUpdatedState(onSeen)
  LaunchedEffect(listState) {
    // the visible items are in order, so the first article is the newest
    snapshotFlow {
      listState.layoutInfo.visibleItemsInfo.firstNotNullOfOrNull { latestCards[it.key]?.publishedAt }
    }.collect { date -> date?.let(currentOnSeen) }
  }
}

// "3 PM", or "15:00" on a phone set to the 24-hour clock
private fun hourFormat(context: Context): java.text.DateFormat {
  val skeleton = if (DateFormat.is24HourFormat(context)) "Hm" else "ha"
  val locale = Locale.getDefault()
  return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
}

private fun startOfHour(millis: Long): Date =
  Calendar
    .getInstance()
    .apply {
      timeInMillis = millis
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }.time

/** [hour] is shown while the header is pinned, and names the hour of the article just below it. */
@Composable
private fun DayHeader(day: Day, hour: String?) {
  val name = stringResource(if (day == Day.TODAY) R.string.today else R.string.yesterday)
  Text(
    text = hour?.let { stringResource(R.string.day_at_hour, name, it) } ?: name,
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.primary,
    modifier =
      Modifier
        .fillMaxWidth()
        .background(MaterialTheme.colorScheme.background)
        .padding(vertical = Dimen.small)
        .semantics { heading() }
  )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArticleItem(article: ArticleCard, time: String, postAction: (MainAction) -> Unit, modifier: Modifier = Modifier) {
  val readLabel = stringResource(R.string.read)
  val container by
    animateColorAsState(
      if (article.read) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainerHigh
    )
  val alpha by animateFloatAsState(if (article.read) READ_ALPHA else 1f)
  SwipeToRead(
    read = article.read,
    onSwipe = { postAction(MainAction.ToggleRead(article)) },
    modifier = modifier.widthIn(max = Dimen.maxContent).fillMaxWidth()
  ) {
    Card(
      colors = CardDefaults.cardColors(containerColor = container),
      modifier =
        Modifier
          .fillMaxWidth()
          .clip(CardDefaults.shape)
          .combinedClickable(
            onClick = { postAction(MainAction.OpenArticle(article)) },
            onLongClick = { postAction(MainAction.ToggleRead(article)) },
            onLongClickLabel = stringResource(if (article.read) R.string.mark_unread else R.string.mark_read)
          ).semantics { if (article.read) stateDescription = readLabel }
    ) {
      Column(
        verticalArrangement = Arrangement.spacedBy(Dimen.small),
        modifier = Modifier.graphicsLayer { this.alpha = alpha }.padding(Dimen.medium)
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Dimen.small), verticalAlignment = Alignment.CenterVertically) {
          FeedLogo(article.feedName, article.logoUrl)
          Text(
            text = article.feedName,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
          )
          Text(time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Dimen.medium)) {
          Column(verticalArrangement = Arrangement.spacedBy(Dimen.xsmall), modifier = Modifier.weight(1f)) {
            Text(
              text = article.title,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              // larger text fits fewer words on a line
              maxLines = ceil(HEADLINE_LINES * LocalDensity.current.fontScale).toInt().coerceAtLeast(HEADLINE_LINES),
              overflow = TextOverflow.Ellipsis
            )
            article.summary?.let {
              Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
              )
            }
          }
          ArticleImage(article.imageUrl)
        }
      }
    }
  }
}

@Composable
private fun ArticleImage(url: String?) {
  var failed by remember(url) { mutableStateOf(false) }
  if (url == null || failed) return
  AsyncImage(
    model = url,
    contentDescription = null,
    contentScale = ContentScale.Crop,
    onError = { failed = true },
    modifier =
      Modifier
        .size(Dimen.articleImage)
        .clip(MaterialTheme.shapes.small)
        .background(MaterialTheme.colorScheme.surfaceVariant)
  )
}

@PreviewLightDark
@Composable
private fun MainPreview() {
  fun article(guid: String, read: Boolean) =
    ArticleCard(
      id = ArticleId(1, guid),
      feedName = "Example News",
      logoUrl = null,
      title = "A headline that is long enough to need a second line on a phone",
      summary = "The first sentence of the article, which is cut off after two lines when it runs on for longer than that.",
      link = "https://example.com",
      imageUrl = "https://example.com/image.png",
      publishedAt = 0,
      read = read
    )
  AppTheme {
    MainView(
      MainState(
        loading = false,
        feedCount = 1,
        folders = listOf("Security", "Tech News"),
        days =
          listOf(
            DaySection(Day.TODAY, listOf(article("1", false), article("2", true))),
            DaySection(Day.YESTERDAY, listOf(article("3", false)))
          )
      )
    )
  }
}