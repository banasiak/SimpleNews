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
  // read by missingApps, so it comes before the state
  private var dismissed = emptySet<String>()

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
      combine(
        settings.updates,
        settings.markReadOnScroll,
        settings.dismissedApps,
        repository.feeds,
        repository.fetchStates
      ) { updates, markReadOnScroll, dismissedApps, feeds, states ->
        // added to, never replaced: a dismissal holds even before, or without, its save landing.
        // The installed apps are looked up again only when the set grows, not on every emission
        val all = dismissed + dismissedApps
        val otherApps = if (all == dismissed) state.otherApps else missingApps(all)
        dismissed = all
        state.copy(
          loading = false,
          otherApps = otherApps,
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
      SettingsAction.DismissOtherApps -> {
        // a second tap while the card fades out
        if (state.otherApps.isEmpty()) return
        // every app, installed or not, so uninstalling one later doesn't bring the section back
        val all = OtherApp.entries.map { it.packageName }.toSet()
        dismissed = dismissed + all
        state = state.copy(otherApps = emptyList())
        viewModelScope.launch { settings.dismissApps(all) }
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

  private fun missingApps(dismissed: Set<String> = this.dismissed): List<OtherApp> =
    OtherApp.entries.filterNot { it.packageName in dismissed || apps.has(it.packageName) }
}

// the released app's ID, which a debug build's own ID adds a suffix to
private const val PLAY_PACKAGE = "com.banasiak.android.simplenews"
private const val SOURCE_URL = "https://github.com/banasiak/SimpleNews"
private const val WEBSITE_URL = "https://www.banasiak.com"