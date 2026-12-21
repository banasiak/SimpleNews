package com.banasiak.android.simplenews.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.banasiak.android.simplenews.common.BuildInfo
import com.banasiak.android.simplenews.common.InstalledApps
import com.banasiak.android.simplenews.data.FeedRepository
import com.banasiak.android.simplenews.data.SettingsStore
import com.banasiak.android.simplenews.data.feedHealth
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
  private val repository: FeedRepository,
  private val settings: SettingsStore,
  buildInfo: BuildInfo,
  private val apps: InstalledApps
) : ViewModel() {
  private var state =
    SettingsState(otherApps = missingApps(), versionCode = buildInfo.versionCode, debug = buildInfo.debug)
    private set(value) {
      field = value
      Timber.d("emitState(): $value")
      _stateFlow.tryEmit(value)
    }

  private val _stateFlow = MutableStateFlow(state)
  val stateFlow = _stateFlow.asStateFlow()

  private val _effectFlow = MutableSharedFlow<SettingsEffect>(extraBufferCapacity = 1)
  val effectFlow = _effectFlow.asSharedFlow()

  init {
    viewModelScope.launch {
      combine(settings.updates, settings.markReadOnScroll, repository.feeds, repository.fetchStates) {
        updates,
        markReadOnScroll,
        feeds,
        states
        ->
        state.copy(
          loading = false,
          interval = updates.interval,
          wifiOnly = updates.wifiOnly,
          markReadOnScroll = markReadOnScroll,
          feedCount = feeds.size,
          brokenCount = feedHealth(feeds, states).errors.size
        )
      }.collect { state = it }
    }
  }

  fun postAction(action: SettingsAction) {
    Timber.d("postAction(): $action")
    when (action) {
      SettingsAction.Back -> {
        _effectFlow.tryEmit(SettingsEffect.NavBack)
      }
      SettingsAction.Resume -> {
        // the user can install it from the card and come back
        state = state.copy(otherApps = missingApps())
      }
      SettingsAction.TapFeeds -> {
        _effectFlow.tryEmit(SettingsEffect.ToFeeds)
      }
      is SettingsAction.TapOtherApp -> {
        _effectFlow.tryEmit(SettingsEffect.OpenLink(action.app.listing))
      }
      SettingsAction.TapApp -> {
        _effectFlow.tryEmit(SettingsEffect.OpenLink(playListing(PLAY_PACKAGE)))
      }
      SettingsAction.TapSourceCode -> {
        _effectFlow.tryEmit(SettingsEffect.OpenLink(SOURCE_URL))
      }
      SettingsAction.TapFootnote -> {
        _effectFlow.tryEmit(SettingsEffect.OpenInTab(WEBSITE_URL))
      }
      is SettingsAction.SetInterval -> {
        viewModelScope.launch { settings.setInterval(action.interval) }
      }
      is SettingsAction.SetWifiOnly -> {
        viewModelScope.launch { settings.setWifiOnly(action.wifiOnly) }
      }
      is SettingsAction.SetMarkReadOnScroll -> {
        viewModelScope.launch { settings.setMarkReadOnScroll(action.markReadOnScroll) }
      }
    }
  }

  private fun missingApps(): List<OtherApp> = OtherApp.entries.filterNot { apps.has(it.packageName) }
}

// the released app's ID, which a debug build's own ID adds a suffix to
private const val PLAY_PACKAGE = "com.banasiak.android.simplenews"
private const val SOURCE_URL = "https://github.com/banasiak/SimpleNews"
private const val WEBSITE_URL = "https://www.banasiak.com"