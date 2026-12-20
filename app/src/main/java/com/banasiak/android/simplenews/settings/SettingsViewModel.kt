package com.banasiak.android.simplenews.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
  private val settings: SettingsStore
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

  init {
    viewModelScope.launch {
      combine(settings.updates, repository.feeds, repository.fetchStates) { updates, feeds, states ->
        SettingsState(
          loading = false,
          interval = updates.interval,
          wifiOnly = updates.wifiOnly,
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
      SettingsAction.TapFeeds -> {
        _effectFlow.tryEmit(SettingsEffect.ToFeeds)
      }
      is SettingsAction.SetInterval -> {
        viewModelScope.launch { settings.setInterval(action.interval) }
      }
      is SettingsAction.SetWifiOnly -> {
        viewModelScope.launch { settings.setWifiOnly(action.wifiOnly) }
      }
    }
  }
}