package com.banasiak.android.simplenews.feeds

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.banasiak.android.simplenews.common.ApplicationScope
import com.banasiak.android.simplenews.common.DefaultDispatcher
import com.banasiak.android.simplenews.common.attempt
import com.banasiak.android.simplenews.data.AddressResult
import com.banasiak.android.simplenews.data.Feed
import com.banasiak.android.simplenews.data.FeedRepository
import com.banasiak.android.simplenews.data.FetchError
import com.banasiak.android.simplenews.data.RemovedFeed
import com.banasiak.android.simplenews.data.feedHealth
import com.banasiak.android.simplenews.data.logo
import com.banasiak.android.simplenews.opml.parseOpml
import com.banasiak.android.simplenews.opml.writeOpml
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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

  private val _effectFlow = MutableSharedFlow<FeedsEffect>(extraBufferCapacity = 1)
  val effectFlow = _effectFlow.asSharedFlow()

  private var checkJob: Job? = null
  private var lastRemoved: RemovedFeed? = null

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
        _effectFlow.tryEmit(FeedsEffect.NavBack)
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
        import(action.uri)
      }
      is FeedsAction.ExportFile -> {
        export(action.uri, action.title)
      }
    }
  }

  // typing "news" uses the existing "News", rather than making a second folder
  private fun folderNamed(name: String?): String? {
    val trimmed = name?.trim()?.ifEmpty { null } ?: return null
    return state.folders.find { it == trimmed } ?: state.folders.find { it.equals(trimmed, ignoreCase = true) } ?: trimmed
  }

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
          if (form.feed == null) _effectFlow.tryEmit(FeedsEffect.ShowAdded(result.title))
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
            AddressResult.Duplicate -> form?.copy(error = AddressError.DUPLICATE)
            AddressResult.InvalidUrl -> form?.copy(error = AddressError.INVALID_URL)
            is AddressResult.Failed -> form?.copy(error = result.error.toAddressError())
          }
      )
  }

  private fun remove(feed: Feed) {
    state = state.copy(openFeedId = null)
    viewModelScope.launch {
      // null for a second tap, which mustn't replace what Undo brings back
      lastRemoved = repository.remove(feed) ?: return@launch
      _effectFlow.tryEmit(FeedsEffect.ShowRemoved(feed.title))
    }
  }

  private fun undoRemove() {
    val removed = lastRemoved ?: return
    lastRemoved = null
    viewModelScope.launch { repository.restore(removed) }
  }

  private fun import(uri: String) {
    viewModelScope.launch {
      val feeds =
        attempt(onFailure = { Timber.w(it, "Import failed") }) {
          withContext(dispatcher) { parseOpml(documents.read(uri)) }
        }
      if (feeds == null) {
        _effectFlow.tryEmit(FeedsEffect.ShowImportFailed)
        return@launch
      }
      val count = repository.import(feeds)
      _effectFlow.tryEmit(FeedsEffect.ShowImported(count))
      if (count > 0) {
        // the user can leave this screen before dozens of feeds have loaded
        applicationScope.launch { if (repository.refresh()) repository.refreshLogos() }
      }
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
      _effectFlow.tryEmit(count?.let { FeedsEffect.ShowExported(it) } ?: FeedsEffect.ShowExportFailed)
    }
  }
}

private fun FetchError.toAddressError(): AddressError =
  when (this) {
    FetchError.OFFLINE -> AddressError.OFFLINE
    FetchError.NOT_FOUND -> AddressError.NOT_FOUND
    FetchError.SERVER -> AddressError.SERVER
    FetchError.TOO_LARGE -> AddressError.TOO_LARGE
    FetchError.NOT_A_FEED -> AddressError.NOT_A_FEED
  }