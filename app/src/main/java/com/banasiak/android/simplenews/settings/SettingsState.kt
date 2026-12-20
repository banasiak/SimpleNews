package com.banasiak.android.simplenews.settings

import com.banasiak.android.simplenews.data.UpdateInterval

data class SettingsState(
  val loading: Boolean = true,
  val interval: UpdateInterval = UpdateInterval.HOUR_1,
  val wifiOnly: Boolean = false,
  val feedCount: Int = 0,
  val brokenCount: Int = 0
)

sealed class SettingsAction {
  data object Back : SettingsAction()

  data object TapFeeds : SettingsAction()

  data class SetInterval(val interval: UpdateInterval) : SettingsAction()

  data class SetWifiOnly(val wifiOnly: Boolean) : SettingsAction()
}

sealed class SettingsEffect {
  data object NavBack : SettingsEffect()

  data object ToFeeds : SettingsEffect()
}