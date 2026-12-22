package com.banasiak.android.simplenews.main

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.banasiak.android.simplenews.MainDispatcherRule
import com.banasiak.android.simplenews.data.Article
import com.banasiak.android.simplenews.data.ArticleId
import com.banasiak.android.simplenews.data.Feed
import com.banasiak.android.simplenews.data.FeedRepository
import com.banasiak.android.simplenews.data.FetchState
import com.banasiak.android.simplenews.data.SettingsStore
import com.banasiak.android.simplenews.data.id
import com.banasiak.android.simplenews.feeds.FeedsStart
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

@ExtendWith(MainDispatcherRule::class)
class MainViewModelTests {
  private val zone = ZoneId.of("America/Denver")
  private val clock = mockk<Clock> { every { zone } returns this@MainViewModelTests.zone }
  private val feeds =
    MutableStateFlow(listOf(Feed(1, "https://a.com", "A", folder = "News"), Feed(2, "https://b.com", "B", folder = "Tech")))
  private val articles =
    MutableStateFlow(
      listOf(
        article(1, "late", "2026-12-20T05:00:00Z"),
        article(2, "early", "2026-12-19T07:00:00Z", read = true),
        article(1, "before midnight", "2026-12-19T06:59:00Z")
      )
    )
  private val refreshing = MutableStateFlow(false)
  private val repository =
    mockk<FeedRepository>(relaxed = true) {
      every { feeds } returns this@MainViewModelTests.feeds
      every { fetchStates } returns MutableStateFlow(mapOf(1L to FetchState(1, logoUrl = "https://a.com/i.png")))
      every { refreshing } returns this@MainViewModelTests.refreshing
      every { articlesSince(any()) } returns articles
      coEvery { setRead(any(), any()) } answers {
        val ids = firstArg<List<ArticleId>>()
        val shown = this@MainViewModelTests.articles
        shown.value = shown.value.map { if (it.id in ids) it.copy(read = secondArg()) else it }
      }
    }

  private val hideRead = MutableStateFlow(false)
  private val markReadOnScroll = MutableStateFlow(true)
  private val settings =
    mockk<SettingsStore> {
      every { hideRead } returns this@MainViewModelTests.hideRead
      every { markReadOnScroll } returns this@MainViewModelTests.markReadOnScroll
      coEvery { setHideRead(any()) } answers { this@MainViewModelTests.hideRead.value = firstArg() }
    }

  init {
    every { clock.instant() } returns Instant.parse("2026-12-20T06:00:00Z")
  }

  private fun article(feedId: Long, guid: String, at: String, read: Boolean = false) =
    Article(feedId, guid, guid, null, "https://example.com/$guid", null, Instant.parse(at).toEpochMilli(), read = read)

  private fun viewModel(saved: SavedStateHandle = SavedStateHandle()) =
    MainViewModel(
      saved,
      repository,
      settings,
      clock,
      Dispatchers.Unconfined
    )

  private fun MainViewModel.shown() = stateFlow.value.days.map { section -> section.day to section.articles.map { it.title } }

  @Test
  fun `a saved state of the wrong type is ignored`() =
    runTest {
      // another app's intent can put anything under the key the state is saved with
      viewModel(SavedStateHandle(mapOf("state" to "hello"))).stateFlow.value.folder shouldBeEqualTo null
    }

  @Test
  fun `splits the days at local midnight`() =
    runTest {
      val vm = viewModel()
      vm.shown() shouldBeEqualTo listOf(Day.TODAY to listOf("late", "early"), Day.YESTERDAY to listOf("before midnight"))
      vm.stateFlow.value.folders shouldBeEqualTo listOf("News", "Tech")
      vm.stateFlow.value.days.first().articles.first().run {
        feedName shouldBeEqualTo "A"
        logoUrl shouldBeEqualTo "https://a.com/i.png"
      }
    }

  @Test
  fun `coming back the next day moves the window`() =
    runTest {
      val vm = viewModel()
      every { clock.instant() } returns Instant.parse("2026-12-20T07:30:00Z")
      vm.postAction(MainAction.Resume)
      verify { repository.articlesSince(Instant.parse("2026-12-19T07:00:00Z")) }
      vm.shown().first() shouldBeEqualTo (Day.YESTERDAY to listOf("late", "early", "before midnight"))
    }

  @Test
  fun `a folder filters the list, and is saved`() =
    runTest {
      val saved = SavedStateHandle()
      viewModel(saved).postAction(MainAction.SelectFolder("Tech"))
      viewModel(saved).run {
        stateFlow.value.folder shouldBeEqualTo "Tech"
        shown() shouldBeEqualTo listOf(Day.TODAY to listOf("early"))
      }
    }

  @Test
  fun `a folder that is gone falls back to all`() =
    runTest {
      val vm = viewModel()
      vm.postAction(MainAction.SelectFolder("Tech"))
      feeds.value = feeds.value.take(1)
      vm.stateFlow.value.folder shouldBeEqualTo null
    }

  @Test
  fun `opening an article marks it read`() =
    runTest {
      val vm = viewModel()
      vm.effectFlow.test {
        vm.postAction(MainAction.OpenArticle(vm.stateFlow.value.days[0].articles[0]))
        awaitItem() shouldBeEqualTo MainEffect.OpenUrl("https://example.com/late")
        coVerify { repository.setRead(listOf(ArticleId(1, "late")), true) }
      }
    }

  @Test
  fun `a swipe or a long press switches the read mark`() =
    runTest {
      val vm = viewModel()
      val (unread, read) = vm.stateFlow.value.days[0].articles
      vm.postAction(MainAction.ToggleRead(unread))
      vm.postAction(MainAction.ToggleRead(read))
      coVerify { repository.setRead(listOf(ArticleId(1, "late")), true) }
      coVerify { repository.setRead(listOf(ArticleId(2, "early")), false) }
    }

  @Test
  fun `mark all covers the folder on screen, and undo leaves earlier read marks`() =
    runTest {
      val vm = viewModel()
      vm.effectFlow.test {
        vm.postAction(MainAction.MarkAllRead)
        val marked = listOf(ArticleId(1, "late"), ArticleId(1, "before midnight"))
        awaitItem() shouldBeEqualTo MainEffect.ShowMarkedRead(marked)
        coVerify { repository.setRead(marked, true) }
        vm.postAction(MainAction.UndoMarkAllRead(marked))
        coVerify { repository.setRead(marked, false) }
      }
    }

  @Test
  fun `hiding read articles leaves the unread ones, and can be turned off`() =
    runTest {
      val vm = viewModel()
      vm.postAction(MainAction.ToggleHideRead)
      vm.shown() shouldBeEqualTo listOf(Day.TODAY to listOf("late"), Day.YESTERDAY to listOf("before midnight"))
      vm.stateFlow.value.caughtUp shouldBeEqualTo false
      vm.postAction(MainAction.ToggleHideRead)
      vm.shown().first() shouldBeEqualTo (Day.TODAY to listOf("late", "early"))
    }

  @Test
  fun `with read articles hidden, only a list that was all read counts as caught up`() =
    runTest {
      hideRead.value = true
      val vm = viewModel()
      vm.postAction(MainAction.SelectFolder("Tech"))
      vm.shown() shouldBeEqualTo emptyList()
      vm.stateFlow.value.caughtUp shouldBeEqualTo true
      articles.value = emptyList()
      vm.stateFlow.value.caughtUp shouldBeEqualTo false
    }

  private fun MainViewModel.card(title: String) = stateFlow.value.days.flatMap { it.articles }.first { it.title == title }

  private fun MainViewModel.titles() = shown().flatMap { it.second }

  @Test
  fun `with read articles hidden, an opened one stays and a swiped one leaves`() =
    runTest {
      hideRead.value = true
      val vm = viewModel()
      vm.postAction(MainAction.OpenArticle(vm.card("late")))
      vm.titles() shouldBeEqualTo listOf("late", "before midnight")
      vm.card("late").read shouldBeEqualTo true
      vm.postAction(MainAction.ToggleRead(vm.card("before midnight")))
      vm.titles() shouldBeEqualTo listOf("late")
    }

  @Test
  fun `an opened article swiped back to unread leaves at the next swipe`() =
    runTest {
      hideRead.value = true
      val vm = viewModel()
      vm.postAction(MainAction.OpenArticle(vm.card("late")))
      vm.postAction(MainAction.ToggleRead(vm.card("late")))
      vm.card("late").read shouldBeEqualTo false
      vm.postAction(MainAction.ToggleRead(vm.card("late")))
      vm.titles() shouldBeEqualTo listOf("before midnight")
    }

  @Test
  fun `opened articles survive process death`() =
    runTest {
      hideRead.value = true
      val saved = SavedStateHandle()
      viewModel(saved).run { postAction(MainAction.OpenArticle(card("late"))) }
      viewModel(saved).titles() shouldBeEqualTo listOf("late", "before midnight")
    }

  @Test
  fun `opened articles leave when the user changes the list`() =
    runTest {
      val unread = articles.value
      listOf(MainAction.Refresh, MainAction.SelectFolder("News"), MainAction.MarkAllRead).forEach { action ->
        articles.value = unread
        hideRead.value = true
        val vm = viewModel()
        vm.postAction(MainAction.OpenArticle(vm.card("late")))
        vm.titles().contains("late") shouldBeEqualTo true
        vm.postAction(action)
        vm.titles().contains("late") shouldBeEqualTo false
      }
    }

  @Test
  fun `opened articles leave when read ones are shown and hidden again`() =
    runTest {
      hideRead.value = true
      val vm = viewModel()
      vm.postAction(MainAction.OpenArticle(vm.card("late")))
      repeat(2) { vm.postAction(MainAction.ToggleHideRead) }
      vm.titles() shouldBeEqualTo listOf("before midnight")
    }

  private fun MainViewModel.scrollPast(vararg titles: String) =
    postAction(MainAction.ScrolledPast(titles.map { card(it).id }))

  @Test
  fun `scrolling past an article marks it read`() =
    runTest {
      val vm = viewModel()
      vm.scrollPast("late", "early")
      coVerify(exactly = 1) { repository.setRead(any(), any()) }
      coVerify { repository.setRead(listOf(ArticleId(1, "late")), true) }
      vm.card("late").read shouldBeEqualTo true
    }

  @Test
  fun `while read articles are shown, scrolling past an article doesn't keep it`() =
    runTest {
      val vm = viewModel()
      vm.scrollPast("late")
      vm.stateFlow.value.passed shouldBeEqualTo emptySet()
    }

  @Test
  fun `after process death, articles scrolled past are hidden, and opened ones stay`() =
    runTest {
      hideRead.value = true
      val saved = SavedStateHandle()
      viewModel(saved).run {
        postAction(MainAction.OpenArticle(card("late")))
        scrollPast("before midnight")
        titles() shouldBeEqualTo listOf("late", "before midnight")
      }
      viewModel(saved).titles() shouldBeEqualTo listOf("late")
    }

  @Test
  fun `scrolling marks nothing while the setting is off`() =
    runTest {
      markReadOnScroll.value = false
      val vm = viewModel()
      vm.scrollPast("late")
      coVerify(exactly = 0) { repository.setRead(any(), any()) }
    }

  @Test
  fun `with read articles hidden, one scrolled past stays until the list changes`() =
    runTest {
      hideRead.value = true
      val vm = viewModel()
      vm.scrollPast("late")
      vm.titles() shouldBeEqualTo listOf("late", "before midnight")
      vm.postAction(MainAction.Refresh)
      vm.titles() shouldBeEqualTo listOf("before midnight")
    }

  @Test
  fun `an article marked unread by hand isn't marked read again by scrolling, even after process death`() =
    runTest {
      val saved = SavedStateHandle()
      viewModel(saved).run {
        scrollPast("late")
        postAction(MainAction.ToggleRead(card("late")))
      }
      viewModel(saved).run {
        scrollPast("late")
        card("late").read shouldBeEqualTo false
      }
    }

  @Test
  fun `counts the feeds in the folder on screen`() =
    runTest {
      val vm = viewModel()
      vm.stateFlow.value.feedCount shouldBeEqualTo 2
      vm.postAction(MainAction.SelectFolder("Tech"))
      vm.stateFlow.value.feedCount shouldBeEqualTo 1
    }

  @Test
  fun `the empty screen's buttons go straight to adding a feed or importing`() =
    runTest {
      val vm = viewModel()
      vm.effectFlow.test {
        vm.postAction(MainAction.TapAddFeed)
        awaitItem() shouldBeEqualTo MainEffect.ToFeeds(FeedsStart.ADD)
        vm.postAction(MainAction.TapImport)
        awaitItem() shouldBeEqualTo MainEffect.ToFeeds(FeedsStart.IMPORT)
      }
    }

  @Test
  fun `a refresh keeps the list still, and an article opened meanwhile is marked read`() =
    runTest {
      val vm = viewModel()
      refreshing.value = true
      articles.value = listOf(article(1, "new", "2026-12-20T05:30:00Z")) + articles.value
      vm.postAction(MainAction.OpenArticle(vm.card("late")))
      vm.titles() shouldBeEqualTo listOf("late", "early", "before midnight")
      vm.card("late").read shouldBeEqualTo true
      vm.stateFlow.value.refreshing shouldBeEqualTo true
    }

  @Test
  fun `a refresh that fails says so`() =
    runTest {
      coEvery { repository.refreshWithLogos() } returns false
      val vm = viewModel()
      vm.effectFlow.test {
        vm.postAction(MainAction.Refresh)
        awaitItem() shouldBeEqualTo MainEffect.ShowRefreshFailed
      }
    }
}