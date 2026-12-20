package com.banasiak.android.simplenews.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.banasiak.android.simplenews.common.ApplicationScope
import com.banasiak.android.simplenews.common.DefaultDispatcher
import com.banasiak.android.simplenews.common.attempt
import com.banasiak.android.simplenews.data.AddResult
import com.banasiak.android.simplenews.data.Feed
import com.banasiak.android.simplenews.data.FeedRepository
import com.banasiak.android.simplenews.data.FetchError
import com.banasiak.android.simplenews.data.RemovedFeed
import com.banasiak.android.simplenews.data.SettingsStore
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
class SettingsViewModel @Inject constructor(
  private val repository: FeedRepository,
  private val settings: SettingsStore,
  private val documents: DocumentStore,
  @param:DefaultDispatcher private val dispatcher: CoroutineDispatcher,
  @param:ApplicationScope private val applicationScope: CoroutineScope
) : ViewModel() {
  private var state = SettingsState()
    private set(value) {
      field = value
      Timber.d("emitState(): $value")
      _stateFlow.tryEmit(value)
    }

  private val _stateFlow = MutableStateFlow(state)
  val stateFlow = _stateFlow.asStateFlow()

  private val _effectFlow = MutableSharedFlow<SettingsEffect>(extraBufferCapacity = 1)
  val effectFlow = _effectFlow.asSharedFlow()

  private var addJob: Job? = null
  private var lastRemoved: RemovedFeed? = null

  init {
    viewModelScope.launch {
      combine(settings.updates, repository.feeds, repository.fetchStates) { updates, feeds, fetchStates ->
        val rows = feeds.map { FeedRow(it, fetchStates[it.id]?.error) }.groupBy { it.feed.folder }
        val names = rows.keys.sortedWith(compareBy(nullsLast(String.CASE_INSENSITIVE_ORDER)) { it })
        updates to names.map { FolderSection(it, rows.getValue(it)) }
      }.collect { (updates, folders) ->
        state = state.copy(loading = false, interval = updates.interval, wifiOnly = updates.wifiOnly, folders = folders)
      }
    }
  }

  fun postAction(action: SettingsAction) {
    Timber.d("postAction(): ${action.javaClass.simpleName}")
    when (action) {
      SettingsAction.Back -> {
        _effectFlow.tryEmit(SettingsEffect.NavBack)
      }
      is SettingsAction.SetInterval -> {
        viewModelScope.launch { settings.setInterval(action.interval) }
      }
      is SettingsAction.SetWifiOnly -> {
        viewModelScope.launch { settings.setWifiOnly(action.wifiOnly) }
      }
      SettingsAction.TapAddFeed -> {
        state = state.copy(addFeed = AddFeedState())
      }
      is SettingsAction.EditAddress -> {
        state = state.copy(addFeed = AddFeedState(address = action.address))
      }
      SettingsAction.ConfirmAddFeed -> {
        addFeed()
      }
      SettingsAction.CancelAddFeed -> {
        addJob?.cancel()
        state = state.copy(addFeed = null)
      }
      is SettingsAction.RemoveFeed -> {
        remove(action.feed)
      }
      SettingsAction.UndoRemoveFeed -> {
        undoRemove()
      }
      is SettingsAction.ImportFile -> {
        import(action.uri)
      }
      is SettingsAction.ExportFile -> {
        export(action.uri, action.title)
      }
    }
  }

  private fun addFeed() {
    val form = state.addFeed ?: return
    if (form.checking) return
    state = state.copy(addFeed = form.copy(checking = true, error = null))
    addJob =
      viewModelScope.launch {
        when (val result = repository.add(form.address)) {
          is AddResult.Added -> {
            state = state.copy(addFeed = null)
            _effectFlow.tryEmit(SettingsEffect.ShowAdded(result.title))
            applicationScope.launch { repository.refreshLogos() }
          }
          AddResult.Duplicate -> {
            showAddError(AddFeedError.DUPLICATE)
          }
          AddResult.InvalidUrl -> {
            showAddError(AddFeedError.INVALID_URL)
          }
          is AddResult.Failed -> {
            showAddError(result.error.toAddError())
          }
        }
      }
  }

  private fun showAddError(error: AddFeedError) {
    state = state.copy(addFeed = state.addFeed?.copy(checking = false, error = error))
  }

  private fun remove(feed: Feed) {
    viewModelScope.launch {
      // null for a second tap, which mustn't replace what Undo brings back
      lastRemoved = repository.remove(feed) ?: return@launch
      _effectFlow.tryEmit(SettingsEffect.ShowRemoved(feed.title))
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
        _effectFlow.tryEmit(SettingsEffect.ShowImportFailed)
        return@launch
      }
      val count = repository.import(feeds)
      _effectFlow.tryEmit(SettingsEffect.ShowImported(count))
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
      _effectFlow.tryEmit(count?.let { SettingsEffect.ShowExported(it) } ?: SettingsEffect.ShowExportFailed)
    }
  }
}

private fun FetchError.toAddError(): AddFeedError =
  when (this) {
    FetchError.OFFLINE -> AddFeedError.OFFLINE
    FetchError.NOT_FOUND -> AddFeedError.NOT_FOUND
    FetchError.SERVER -> AddFeedError.SERVER
    FetchError.TOO_LARGE -> AddFeedError.TOO_LARGE
    FetchError.NOT_A_FEED -> AddFeedError.NOT_A_FEED
  }