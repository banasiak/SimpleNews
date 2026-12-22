package com.banasiak.android.simplenews.settings

import com.banasiak.android.simplenews.data.UpdateInterval

data class SettingsState(
  val loading: Boolean = true,
  val interval: UpdateInterval = UpdateInterval.HOUR_1,
  val wifiOnly: Boolean = false,
  val markReadOnScroll: Boolean = false,
  val feedCount: Int = 0,
  val brokenCount: Int = 0,
  val otherApps: List<OtherApp> = emptyList(),
  val versionCode: Int = 0,
  val debug: Boolean = false
)

sealed class SettingsAction {
  data object Back : SettingsAction()

  data object Resume : SettingsAction()

  data object TapFeeds : SettingsAction()

  data class TapOtherApp(val app: OtherApp) : SettingsAction()

  data object DismissOtherApps : SettingsAction()

  data object TapApp : SettingsAction()

  data object TapSourceCode : SettingsAction()

  data object TapFootnote : SettingsAction()

  data class SetInterval(val interval: UpdateInterval) : SettingsAction()

  data class SetWifiOnly(val wifiOnly: Boolean) : SettingsAction()

  data class SetMarkReadOnScroll(val markReadOnScroll: Boolean) : SettingsAction()
}

sealed class SettingsEffect {
  data object NavBack : SettingsEffect()

  data object ToFeeds : SettingsEffect()

  data class OpenLink(val url: String) : SettingsEffect()

  data class OpenInTab(val url: String) : SettingsEffect()
}