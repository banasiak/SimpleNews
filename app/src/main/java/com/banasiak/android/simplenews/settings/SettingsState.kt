package com.banasiak.android.simplenews.settings

import com.banasiak.android.simplenews.data.Feed
import com.banasiak.android.simplenews.data.FetchError
import com.banasiak.android.simplenews.data.UpdateInterval

data class SettingsState(
  val loading: Boolean = true,
  val interval: UpdateInterval = UpdateInterval.HOUR_1,
  val wifiOnly: Boolean = false,
  val folders: List<FolderSection> = emptyList(),
  val addFeed: AddFeedState? = null
) {
  override fun toString(): String =
    "SettingsState(loading=$loading, interval=$interval, wifiOnly=$wifiOnly, " +
      "feeds=${folders.sumOf { it.feeds.size }}, adding=${addFeed != null})"
}

data class FolderSection(val name: String?, val feeds: List<FeedRow>)

data class FeedRow(val feed: Feed, val error: FetchError?)

data class AddFeedState(val address: String = "", val checking: Boolean = false, val error: AddFeedError? = null)

enum class AddFeedError { INVALID_URL, DUPLICATE, OFFLINE, NOT_FOUND, SERVER, TOO_LARGE, NOT_A_FEED }

sealed class SettingsAction {
  data object Back : SettingsAction()

  data class SetInterval(val interval: UpdateInterval) : SettingsAction()

  data class SetWifiOnly(val wifiOnly: Boolean) : SettingsAction()

  data object TapAddFeed : SettingsAction()

  data class EditAddress(val address: String) : SettingsAction()

  data object ConfirmAddFeed : SettingsAction()

  data object CancelAddFeed : SettingsAction()

  data class RemoveFeed(val feed: Feed) : SettingsAction()

  data object UndoRemoveFeed : SettingsAction()

  data class ImportFile(val uri: String) : SettingsAction()

  data class ExportFile(val uri: String, val title: String) : SettingsAction()
}

sealed class SettingsEffect {
  data object NavBack : SettingsEffect()

  data class ShowAdded(val title: String) : SettingsEffect()

  data class ShowRemoved(val title: String) : SettingsEffect()

  data class ShowImported(val count: Int) : SettingsEffect()

  data object ShowImportFailed : SettingsEffect()

  data class ShowExported(val count: Int) : SettingsEffect()

  data object ShowExportFailed : SettingsEffect()
}