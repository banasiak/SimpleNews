package com.banasiak.android.simplenews.settings

import app.cash.turbine.test
import com.banasiak.android.simplenews.MainDispatcherRule
import com.banasiak.android.simplenews.data.AddResult
import com.banasiak.android.simplenews.data.Feed
import com.banasiak.android.simplenews.data.FeedRepository
import com.banasiak.android.simplenews.data.FetchError
import com.banasiak.android.simplenews.data.FetchState
import com.banasiak.android.simplenews.data.RemovedFeed
import com.banasiak.android.simplenews.data.SettingsStore
import com.banasiak.android.simplenews.data.UpdateInterval
import com.banasiak.android.simplenews.data.UpdateSettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.amshove.kluent.shouldBeEqualTo
import org.amshove.kluent.shouldContain
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(MainDispatcherRule::class)
class SettingsViewModelTests {
  private val feed = Feed(1, "https://a.com/", "A", folder = "News")
  private val loose = Feed(2, "https://b.com/", "B")
  private val repository =
    mockk<FeedRepository>(relaxed = true) {
      every { feeds } returns MutableStateFlow(listOf(loose, feed))
      every { fetchStates } returns MutableStateFlow(mapOf(1L to FetchState(1, error = FetchError.NOT_FOUND)))
    }
  private val settings =
    mockk<SettingsStore>(relaxed = true) {
      every { updates } returns MutableStateFlow(UpdateSettings(UpdateInterval.HOURS_4, true))
    }
  private val documents =
    object : DocumentStore {
      val files = mutableMapOf<String, String>()

      override suspend fun read(uri: String) = files[uri] ?: throw IOException()

      override suspend fun write(uri: String, text: String) {
        files[uri] = text
      }
    }

  private fun viewModel() =
    SettingsViewModel(
      repository,
      settings,
      documents,
      Dispatchers.Unconfined,
      CoroutineScope(UnconfinedTestDispatcher())
    )

  @Test
  fun `lists feeds by folder with their errors, and loose ones last`() =
    runTest {
      viewModel().stateFlow.value shouldBeEqualTo
        SettingsState(
          loading = false,
          interval = UpdateInterval.HOURS_4,
          wifiOnly = true,
          folders =
            listOf(
              FolderSection("News", listOf(FeedRow(feed, FetchError.NOT_FOUND))),
              FolderSection(null, listOf(FeedRow(loose, null)))
            )
        )
    }

  @Test
  fun `a failed add keeps the dialog open with the reason`() =
    runTest {
      coEvery { repository.add("a.com") } returns AddResult.Failed(FetchError.NOT_A_FEED)
      val vm = viewModel()
      vm.postAction(SettingsAction.TapAddFeed)
      vm.postAction(SettingsAction.EditAddress("a.com"))
      vm.postAction(SettingsAction.ConfirmAddFeed)
      vm.stateFlow.value.addFeed shouldBeEqualTo AddFeedState("a.com", error = AddFeedError.NOT_A_FEED)
    }

  @Test
  fun `an added feed closes the dialog`() =
    runTest {
      coEvery { repository.add("a.com") } returns AddResult.Added("A")
      val vm = viewModel()
      vm.effectFlow.test {
        vm.postAction(SettingsAction.TapAddFeed)
        vm.postAction(SettingsAction.EditAddress("a.com"))
        vm.postAction(SettingsAction.ConfirmAddFeed)
        awaitItem() shouldBeEqualTo SettingsEffect.ShowAdded("A")
        vm.stateFlow.value.addFeed shouldBeEqualTo null
      }
    }

  @Test
  fun `canceling stops the check`() =
    runTest {
      var canceled = false
      coEvery { repository.add(any()) } coAnswers {
        try {
          awaitCancellation()
        } finally {
          canceled = true
        }
      }
      val vm = viewModel()
      vm.postAction(SettingsAction.TapAddFeed)
      vm.postAction(SettingsAction.ConfirmAddFeed)
      vm.postAction(SettingsAction.CancelAddFeed)
      canceled shouldBeEqualTo true
      vm.stateFlow.value.addFeed shouldBeEqualTo null
    }

  @Test
  fun `a removed feed can be put back once`() =
    runTest {
      val removed = RemovedFeed(feed, null, emptyList())
      // null is the answer to a second tap
      coEvery { repository.remove(feed) } returnsMany listOf(removed, null)
      val vm = viewModel()
      repeat(2) { vm.postAction(SettingsAction.RemoveFeed(feed)) }
      vm.postAction(SettingsAction.UndoRemoveFeed)
      vm.postAction(SettingsAction.UndoRemoveFeed)
      coVerify(exactly = 1) { repository.restore(removed) }
    }

  @Test
  fun `an import refreshes when it added something`() =
    runTest {
      documents.files["in"] = """<opml><body><outline text="A" xmlUrl="https://a.com/"/></body></opml>"""
      coEvery { repository.import(any()) } returns 1
      val vm = viewModel()
      vm.effectFlow.test {
        vm.postAction(SettingsAction.ImportFile("in"))
        awaitItem() shouldBeEqualTo SettingsEffect.ShowImported(1)
        coVerify { repository.refresh() }
        vm.postAction(SettingsAction.ImportFile("missing"))
        awaitItem() shouldBeEqualTo SettingsEffect.ShowImportFailed
      }
    }

  @Test
  fun `an export writes every feed`() =
    runTest {
      coEvery { repository.allFeeds() } returns listOf(feed, loose)
      val vm = viewModel()
      vm.effectFlow.test {
        vm.postAction(SettingsAction.ExportFile("out", "Feeds"))
        awaitItem() shouldBeEqualTo SettingsEffect.ShowExported(2)
        documents.files.getValue("out") shouldContain "https://b.com/"
      }
    }
}