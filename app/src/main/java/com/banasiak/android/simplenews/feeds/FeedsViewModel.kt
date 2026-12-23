package com.banasiak.android.simplenews.feeds

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.banasiak.android.simplenews.common.ApplicationScope
import com.banasiak.android.simplenews.common.DefaultDispatcher
import com.banasiak.android.simplenews.common.attempt
import com.banasiak.android.simplenews.data.AddressResult
import com.banasiak.android.simplenews.data.Feed
import com.banasiak.android.simplenews.data.FeedRepository
import com.banasiak.android.simplenews.data.RemovedFeed
import com.banasiak.android.simplenews.data.feedHealth
import com.banasiak.android.simplenews.data.logo
import com.banasiak.android.simplenews.data.matchFolder
import com.banasiak.android.simplenews.opml.parseOpml
import com.banasiak.android.simplenews.opml.writeOpml
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class FeedsViewModel @Inject constructor(
  private val repository: FeedRepository,
  private val documents: DocumentStore,
  @param:DefaultDispatcher private val dispatcher: CoroutineDispatcher,
  @param:ApplicationScope private val applicationScope: CoroutineScope
) : ViewModel() {
  private var state = FeedsState()
    private set(value) {
      field = value
      Timber.d("emitState(): $value")
      _stateFlow.tryEmit(value)
    }

  private val _stateFlow = MutableStateFlow(state)
  val stateFlow = _stateFlow.asStateFlow()

  // a channel, not a shared flow, so an effect sent while the screen is being recreated, such as
  // during a rotation, waits for it instead of being dropped
  private val effects = Channel<FeedsEffect>(Channel.BUFFERED)
  val effectFlow = effects.receiveAsFlow()

  private var checkJob: Job? = null
  private var lastRemoved: RemovedFeed? = null

  // a file another app opened, and its feeds once read, kept out of the state because there can be
  // thousands
  private var openedFile: String? = null
  private var openedFeeds: List<Feed>? = null
  private var readJob: Job? = null

  init {
    viewModelScope.launch {
      combine(repository.feeds, repository.fetchStates) { feeds, states ->
        val health = feedHealth(feeds, states)
        health.offline to feeds.map { FeedRow(it, health.errors[it.id], states[it.id]?.logo) }
      }.collect { (offline, rows) -> state = state.copy(loading = false, offline = offline, feeds = rows) }
    }
  }

  fun postAction(action: FeedsAction) {
    Timber.d("postAction(): ${action.javaClass.simpleName}")
    when (action) {
      FeedsAction.Back -> {
        effects.trySend(FeedsEffect.NavBack)
      }
      is FeedsAction.Search -> {
        state = state.copy(query = action.query)
      }
      is FeedsAction.OpenFeed -> {
        state = state.copy(openFeedId = action.feed.id)
      }
      FeedsAction.CloseFeed -> {
        state = state.copy(openFeedId = null)
      }
      is FeedsAction.SetFolder -> {
        viewModelScope.launch { repository.setFolder(action.feed.id, folderNamed(action.folder)) }
      }
      FeedsAction.TapAddFeed -> {
        state = state.copy(addressForm = AddressForm())
      }
      is FeedsAction.TapChangeAddress -> {
        state = state.copy(addressForm = AddressForm(feed = action.feed, address = action.feed.url))
      }
      is FeedsAction.ShareAddress -> {
        lookUp(action.address)
      }
      is FeedsAction.EditAddress -> {
        checkJob?.cancel()
        state =
          state.copy(
            addressForm =
              state.addressForm?.copy(
                address = action.address,
                lookingUp = false,
                choices = emptyList(),
                chosen = null,
                error = null
              )
          )
      }
      is FeedsAction.ChooseFeed -> {
        state = state.copy(addressForm = state.addressForm?.copy(chosen = action.feed, error = null))
      }
      is FeedsAction.EditFolder -> {
        state = state.copy(addressForm = state.addressForm?.copy(folder = folderNamed(action.folder)))
      }
      FeedsAction.ConfirmAddress -> {
        checkAddress()
      }
      FeedsAction.CancelAddress -> {
        checkJob?.cancel()
        state = state.copy(addressForm = null)
      }
      is FeedsAction.RemoveFeed -> {
        remove(action.feed)
      }
      FeedsAction.UndoRemoveFeed -> {
        undoRemove()
      }
      is FeedsAction.ImportFile -> {
        viewModelScope.launch { read(action.uri)?.let { importFeeds(it) } }
      }
      is FeedsAction.OpenFile -> {
        openFile(action.uri)
      }
      FeedsAction.ConfirmImport -> {
        val feeds = openedFeeds ?: return
        openedFeeds = null
        state = state.copy(fileImport = state.fileImport?.copy(adding = true))
        viewModelScope.launch {
          importFeeds(feeds)
          state = state.copy(fileImport = null)
        }
      }
      FeedsAction.CancelImport -> {
        if (state.fileImport?.adding == true) return
        readJob?.cancel()
        openedFeeds = null
        state = state.copy(fileImport = null)
      }
      is FeedsAction.ExportFile -> {
        export(action.uri, action.title)
      }
    }
  }

  // typing "news" uses the existing "News", rather than making a second folder
  private fun folderNamed(name: String?): String? = matchFolder(name, state.folders)

  private fun checkAddress() {
    val form = state.addressForm ?: return
    if (form.checking) return
    checkJob?.cancel()
    state = state.copy(addressForm = form.copy(checking = true, lookingUp = false, error = null))
    checkJob =
      viewModelScope.launch {
        val address = form.chosen?.url ?: form.address
        val result = if (form.feed == null) repository.add(address, form.folder) else repository.changeAddress(form.feed, address)
        showResult(result)
        if (result is AddressResult.Saved) {
          if (form.feed == null) effects.trySend(FeedsEffect.ShowAdded(result.title))
          applicationScope.launch { repository.refreshLogos() }
        }
      }
  }

  private fun lookUp(address: String) {
    checkJob?.cancel()
    state = state.copy(addressForm = AddressForm(address = address, lookingUp = true))
    checkJob = viewModelScope.launch { showResult(repository.find(address)) }
  }

  private fun showResult(result: AddressResult) {
    val form = state.addressForm?.copy(checking = false, lookingUp = false)
    state =
      state.copy(
        addressForm =
          when (result) {
            is AddressResult.Saved -> null
            AddressResult.Found -> form
            is AddressResult.Choose -> form?.copy(choices = result.feeds, chosen = result.feeds.first())
            AddressResult.Duplicate -> form?.copy(error = AddressError.Duplicate)
            AddressResult.InvalidUrl -> form?.copy(error = AddressError.InvalidUrl)
            is AddressResult.Failed -> form?.copy(error = AddressError.Fetch(result.error))
          }
      )
  }

  private fun remove(feed: Feed) {
    state = state.copy(openFeedId = null)
    viewModelScope.launch {
      // null for a second tap, which mustn't replace what Undo brings back
      lastRemoved = repository.remove(feed) ?: return@launch
      effects.trySend(FeedsEffect.ShowRemoved(feed.title))
    }
  }

  private fun undoRemove() {
    val removed = lastRemoved ?: return
    lastRemoved = null
    viewModelScope.launch { repository.restore(removed) }
  }

  // any app can open a file here, so nothing is imported until the user confirms. The same file is
  // read once, though the activity asks again after a rotation
  private fun openFile(uri: String) {
    if (uri == openedFile) return
    openedFile = uri
    state = state.copy(fileImport = FileImport())
    readJob =
      viewModelScope.launch {
        val feeds = read(uri)
        if (feeds.isNullOrEmpty()) {
          if (feeds != null) effects.trySend(FeedsEffect.ShowImported(0))
          state = state.copy(fileImport = null)
          return@launch
        }
        openedFeeds = feeds
        state = state.copy(fileImport = FileImport(count = feeds.size))
      }
  }

  // returns the feeds in the OPML file at [uri], or null after reporting why it can't be imported
  private suspend fun read(uri: String): List<Feed>? {
    val feeds =
      attempt(onFailure = { Timber.w(it, "Import failed") }) {
        // one past the limit, so a file over it is refused rather than cut short
        withContext(dispatcher) { parseOpml(documents.read(uri), limit = MAX_IMPORT + 1) }
      }
    if (feeds == null) {
      effects.trySend(FeedsEffect.ShowImportFailed)
      return null
    }
    if (feeds.size > MAX_IMPORT) {
      effects.trySend(FeedsEffect.ShowImportTooLarge(MAX_IMPORT))
      return null
    }
    return feeds
  }

  private suspend fun importFeeds(feeds: List<Feed>) {
    val count = repository.import(feeds)
    effects.trySend(FeedsEffect.ShowImported(count))
    if (count > 0) {
      // the user can leave this screen before dozens of feeds have loaded
      applicationScope.launch { repository.refreshWithLogos() }
    }
  }

  private fun export(uri: String, title: String) {
    viewModelScope.launch {
      val count =
        attempt(onFailure = { Timber.w(it, "Export failed") }) {
          val feeds = repository.allFeeds()
          documents.write(uri, withContext(dispatcher) { writeOpml(title, feeds) })
          feeds.size
        }
      effects.trySend(count?.let { FeedsEffect.ShowExported(it) } ?: FeedsEffect.ShowExportFailed)
    }
  }
}

// far more than anyone follows. Every feed an import adds is fetched right away
private const val MAX_IMPORT = 5000