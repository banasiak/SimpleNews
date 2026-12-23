package com.banasiak.android.simplenews.feeds

import app.cash.turbine.test
import com.banasiak.android.simplenews.MainDispatcherRule
import com.banasiak.android.simplenews.data.AddressResult
import com.banasiak.android.simplenews.data.Feed
import com.banasiak.android.simplenews.data.FeedRepository
import com.banasiak.android.simplenews.data.FetchError
import com.banasiak.android.simplenews.data.FetchState
import com.banasiak.android.simplenews.data.RemovedFeed
import com.banasiak.android.simplenews.feed.SiteFeed
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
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
class FeedsViewModelTests {
  private val feed = Feed(1, "https://a.com/", "A", folder = "News")
  private val loose = Feed(2, "https://b.com/", "B")
  private val repository =
    mockk<FeedRepository>(relaxed = true) {
      every { feeds } returns MutableStateFlow(listOf(loose, feed))
      every { fetchStates } returns
        MutableStateFlow(mapOf(1L to FetchState(1, error = FetchError.NOT_FOUND, feedImageUrl = "https://a.com/i.png")))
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
    FeedsViewModel(
      repository,
      documents,
      Dispatchers.Unconfined,
      CoroutineScope(UnconfinedTestDispatcher())
    )

  @Test
  fun `a broken feed is listed at the top instead of in its folder`() =
    runTest {
      val state = viewModel().stateFlow.value
      state.broken shouldBeEqualTo listOf(FeedRow(feed, FetchError.NOT_FOUND, "https://a.com/i.png"))
      state.sections shouldBeEqualTo listOf(FolderSection(null, listOf(FeedRow(loose, null))))
      state.folders shouldBeEqualTo listOf("News")
    }

  @Test
  fun `folders are in order, with loose feeds last`() {
    val rows = listOf(null, "b", "A").mapIndexed { i, folder -> FeedRow(Feed(i.toLong(), "https://$i.com/", "$i", folder = folder), null) }
    FeedsState(feeds = rows).sections.map { it.name } shouldBeEqualTo listOf("A", "b", null)
  }

  @Test
  fun `search looks at names, addresses and folders`() =
    runTest {
      val vm = viewModel()
      fun found(query: String): List<Feed> {
        vm.postAction(FeedsAction.Search(query))
        return with(vm.stateFlow.value) { (broken + sections.flatMap { it.feeds }).map { it.feed } }
      }
      found("news ") shouldBeEqualTo listOf(feed)
      found("B.COM") shouldBeEqualTo listOf(loose)
      found("zzz") shouldBeEqualTo emptyList()
      found(" ") shouldBeEqualTo listOf(feed, loose)
    }

  @Test
  fun `a feed moves to an existing folder, a new one or none`() =
    runTest {
      val vm = viewModel()
      vm.postAction(FeedsAction.SetFolder(loose, " news "))
      vm.postAction(FeedsAction.SetFolder(loose, "Other"))
      vm.postAction(FeedsAction.SetFolder(feed, null))
      coVerifyOrder {
        repository.setFolder(2, "News")
        repository.setFolder(2, "Other")
        repository.setFolder(1, null)
      }
    }

  @Test
  fun `changing an address keeps the details open`() =
    runTest {
      coEvery { repository.changeAddress(feed, "c.com") } returns AddressResult.Saved("A")
      val vm = viewModel()
      vm.postAction(FeedsAction.OpenFeed(feed))
      vm.postAction(FeedsAction.TapChangeAddress(feed))
      vm.stateFlow.value.addressForm shouldBeEqualTo AddressForm(feed, "https://a.com/")
      vm.postAction(FeedsAction.EditAddress("c.com"))
      vm.postAction(FeedsAction.ConfirmAddress)
      vm.stateFlow.value.addressForm shouldBeEqualTo null
      vm.stateFlow.value.openFeed shouldBeEqualTo FeedRow(feed, FetchError.NOT_FOUND, "https://a.com/i.png")
      coVerify(exactly = 0) { repository.add(any(), any()) }
    }

  @Test
  fun `a failed add keeps the dialog open with the reason`() =
    runTest {
      coEvery { repository.add("a.com", "News") } returns AddressResult.Failed(FetchError.NOT_A_FEED)
      val vm = viewModel()
      vm.postAction(FeedsAction.TapAddFeed)
      vm.postAction(FeedsAction.EditAddress("a.com"))
      vm.postAction(FeedsAction.EditFolder("news"))
      vm.postAction(FeedsAction.ConfirmAddress)
      vm.stateFlow.value.addressForm shouldBeEqualTo
        AddressForm(address = "a.com", folder = "News", error = AddressError.Fetch(FetchError.NOT_A_FEED))
    }

  @Test
  fun `a website with several feeds lets the user choose one`() =
    runTest {
      val news = SiteFeed("https://a.com/news", "News")
      val sport = SiteFeed("https://a.com/sport", "Sport")
      coEvery { repository.add("a.com", null) } returns AddressResult.Choose(listOf(news, sport))
      coEvery { repository.add(sport.url, null) } returns AddressResult.Saved("Sport")
      val vm = viewModel()
      vm.postAction(FeedsAction.TapAddFeed)
      vm.postAction(FeedsAction.EditAddress("a.com"))
      vm.postAction(FeedsAction.ConfirmAddress)
      vm.stateFlow.value.addressForm shouldBeEqualTo AddressForm(address = "a.com", choices = listOf(news, sport), chosen = news)
      vm.postAction(FeedsAction.ChooseFeed(sport))
      vm.postAction(FeedsAction.ConfirmAddress)
      vm.stateFlow.value.addressForm shouldBeEqualTo null
      coVerify { repository.add(sport.url, null) }
    }

  @Test
  fun `a shared address is looked up, and added only when the user says so`() =
    runTest {
      val found = CompletableDeferred<AddressResult>()
      val feeds = listOf(SiteFeed("https://a.com/1", "1"), SiteFeed("https://a.com/2", "2"))
      coEvery { repository.find("https://a.com/") } coAnswers { found.await() }
      val vm = viewModel()
      vm.postAction(FeedsAction.ShareAddress("https://a.com/"))
      vm.stateFlow.value.addressForm shouldBeEqualTo AddressForm(address = "https://a.com/", lookingUp = true)
      vm.postAction(FeedsAction.EditFolder("News"))
      found.complete(AddressResult.Choose(feeds))
      vm.stateFlow.value.addressForm shouldBeEqualTo
        AddressForm(address = "https://a.com/", folder = "News", choices = feeds, chosen = feeds.first())
      coVerify(exactly = 0) { repository.add(any(), any()) }
    }

  @Test
  fun `adding or editing a shared address stops the lookup`() =
    runTest {
      val found = CompletableDeferred<AddressResult>()
      coEvery { repository.find(any()) } coAnswers { found.await() }
      coEvery { repository.add("https://a.com/", null) } returns AddressResult.Saved("A")
      val vm = viewModel()
      vm.postAction(FeedsAction.ShareAddress("https://a.com/"))
      vm.postAction(FeedsAction.ConfirmAddress)
      vm.stateFlow.value.addressForm shouldBeEqualTo null
      vm.postAction(FeedsAction.ShareAddress("https://a.com/"))
      vm.postAction(FeedsAction.EditAddress("b.com"))
      found.complete(AddressResult.Duplicate)
      vm.stateFlow.value.addressForm shouldBeEqualTo AddressForm(address = "b.com")
    }

  @Test
  fun `editing the address clears the feeds to choose from`() =
    runTest {
      coEvery { repository.add("a.com", null) } returns
        AddressResult.Choose(listOf(SiteFeed("https://a.com/1", "1"), SiteFeed("https://a.com/2", "2")))
      val vm = viewModel()
      vm.postAction(FeedsAction.TapAddFeed)
      vm.postAction(FeedsAction.EditAddress("a.com"))
      vm.postAction(FeedsAction.ConfirmAddress)
      vm.postAction(FeedsAction.EditAddress("b.com"))
      vm.stateFlow.value.addressForm shouldBeEqualTo AddressForm(address = "b.com")
    }

  @Test
  fun `an added feed closes the dialog`() =
    runTest {
      coEvery { repository.add("a.com", "News") } returns AddressResult.Saved("A")
      val vm = viewModel()
      vm.effectFlow.test {
        vm.postAction(FeedsAction.TapAddFeed)
        vm.postAction(FeedsAction.EditAddress("a.com"))
        vm.postAction(FeedsAction.EditFolder("news"))
        vm.postAction(FeedsAction.ConfirmAddress)
        awaitItem() shouldBeEqualTo FeedsEffect.ShowAdded("A")
        vm.stateFlow.value.addressForm shouldBeEqualTo null
      }
    }

  @Test
  fun `canceling stops the check`() =
    runTest {
      var canceled = false
      coEvery { repository.add(any(), any()) } coAnswers {
        try {
          awaitCancellation()
        } finally {
          canceled = true
        }
      }
      val vm = viewModel()
      vm.postAction(FeedsAction.TapAddFeed)
      vm.postAction(FeedsAction.ConfirmAddress)
      vm.postAction(FeedsAction.CancelAddress)
      canceled shouldBeEqualTo true
      vm.stateFlow.value.addressForm shouldBeEqualTo null
    }

  @Test
  fun `a removed feed can be put back once`() =
    runTest {
      val removed = RemovedFeed(feed, null, emptyList())
      // null is the answer to a second tap
      coEvery { repository.remove(feed) } returnsMany listOf(removed, null)
      val vm = viewModel()
      repeat(2) { vm.postAction(FeedsAction.RemoveFeed(feed)) }
      vm.postAction(FeedsAction.UndoRemoveFeed)
      vm.postAction(FeedsAction.UndoRemoveFeed)
      coVerify(exactly = 1) { repository.restore(removed) }
    }

  @Test
  fun `an import refreshes when it added something`() =
    runTest {
      documents.files["in"] = """<opml><body><outline text="A" xmlUrl="https://a.com/"/></body></opml>"""
      coEvery { repository.import(any()) } returns 1
      val vm = viewModel()
      vm.effectFlow.test {
        vm.postAction(FeedsAction.ImportFile("in"))
        awaitItem() shouldBeEqualTo FeedsEffect.ShowImported(1)
        coVerify { repository.refreshWithLogos() }
        vm.postAction(FeedsAction.ImportFile("missing"))
        awaitItem() shouldBeEqualTo FeedsEffect.ShowImportFailed
      }
    }

  @Test
  fun `a file another app opened is imported only after the user confirms`() =
    runTest {
      documents.files["in"] =
        """<opml><body><outline text="A" xmlUrl="https://a.com/"/><outline text="B" xmlUrl="https://b.com/"/></body></opml>"""
      coEvery { repository.import(any()) } returns 2
      val vm = viewModel()
      vm.effectFlow.test {
        vm.postAction(FeedsAction.OpenFile("in"))
        vm.stateFlow.value.fileImport shouldBeEqualTo FileImport(count = 2)
        coVerify(exactly = 0) { repository.import(any()) }
        // asked again after a rotation, the same file isn't read again
        documents.files["in"] = "changed"
        vm.postAction(FeedsAction.OpenFile("in"))
        vm.stateFlow.value.fileImport shouldBeEqualTo FileImport(count = 2)

        vm.postAction(FeedsAction.ConfirmImport)
        awaitItem() shouldBeEqualTo FeedsEffect.ShowImported(2)
        vm.stateFlow.value.fileImport shouldBeEqualTo null
        coVerify(exactly = 1) { repository.import(match { it.size == 2 }) }
        coVerify { repository.refreshWithLogos() }
      }
    }

  @Test
  fun `a file another app opened can be turned down, or fail before asking`() =
    runTest {
      documents.files["in"] = """<opml><body><outline text="A" xmlUrl="https://a.com/"/></body></opml>"""
      documents.files["empty"] = "<opml><body></body></opml>"
      documents.files["other"] = "This is not a feed list"
      val vm = viewModel()
      vm.effectFlow.test {
        vm.postAction(FeedsAction.OpenFile("in"))
        vm.postAction(FeedsAction.CancelImport)
        vm.stateFlow.value.fileImport shouldBeEqualTo null
        vm.postAction(FeedsAction.ConfirmImport)
        vm.postAction(FeedsAction.OpenFile("empty"))
        awaitItem() shouldBeEqualTo FeedsEffect.ShowImported(0)
        vm.postAction(FeedsAction.OpenFile("other"))
        awaitItem() shouldBeEqualTo FeedsEffect.ShowImportFailed
        vm.postAction(FeedsAction.OpenFile("missing"))
        awaitItem() shouldBeEqualTo FeedsEffect.ShowImportFailed
        vm.stateFlow.value.fileImport shouldBeEqualTo null
      }
      coVerify(exactly = 0) { repository.import(any()) }
    }

  @Test
  fun `an outcome reported while no screen is collecting waits for the next one`() =
    runTest {
      val vm = viewModel()
      // as if the activity were being recreated by a rotation when the read failed
      vm.postAction(FeedsAction.OpenFile("missing"))
      vm.effectFlow.test { awaitItem() shouldBeEqualTo FeedsEffect.ShowImportFailed }
    }

  @Test
  fun `the import can't be turned down once it's adding the feeds`() =
    runTest {
      documents.files["in"] = """<opml><body><outline text="A" xmlUrl="https://a.com/"/></body></opml>"""
      val gate = CompletableDeferred<Unit>()
      coEvery { repository.import(any()) } coAnswers {
        gate.await()
        1
      }
      val vm = viewModel()
      vm.effectFlow.test {
        vm.postAction(FeedsAction.OpenFile("in"))
        vm.postAction(FeedsAction.ConfirmImport)
        vm.stateFlow.value.fileImport shouldBeEqualTo FileImport(count = 1, adding = true)
        vm.postAction(FeedsAction.CancelImport)
        vm.stateFlow.value.fileImport shouldBeEqualTo FileImport(count = 1, adding = true)
        gate.complete(Unit)
        awaitItem() shouldBeEqualTo FeedsEffect.ShowImported(1)
        vm.stateFlow.value.fileImport shouldBeEqualTo null
      }
    }

  @Test
  fun `an import with too many feeds adds none`() =
    runTest {
      val outlines = (0..5000).joinToString("") { """<outline text="$it" xmlUrl="https://a.com/$it"/>""" }
      documents.files["in"] = "<opml><body>$outlines</body></opml>"
      val vm = viewModel()
      vm.effectFlow.test {
        vm.postAction(FeedsAction.ImportFile("in"))
        awaitItem() shouldBeEqualTo FeedsEffect.ShowImportTooLarge(5000)
      }
      coVerify(exactly = 0) { repository.import(any()) }
    }

  @Test
  fun `an export writes every feed`() =
    runTest {
      coEvery { repository.allFeeds() } returns listOf(feed, loose)
      val vm = viewModel()
      vm.effectFlow.test {
        vm.postAction(FeedsAction.ExportFile("out", "Feeds"))
        awaitItem() shouldBeEqualTo FeedsEffect.ShowExported(2)
        documents.files.getValue("out") shouldContain "https://b.com/"
      }
    }
}