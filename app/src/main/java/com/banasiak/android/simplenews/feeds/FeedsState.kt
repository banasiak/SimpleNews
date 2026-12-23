package com.banasiak.android.simplenews.feeds

import com.banasiak.android.simplenews.data.FOLDER_ORDER
import com.banasiak.android.simplenews.data.Feed
import com.banasiak.android.simplenews.data.FetchError
import com.banasiak.android.simplenews.data.folders
import com.banasiak.android.simplenews.feed.SiteFeed
import kotlinx.serialization.Serializable

// what the Feeds screen opens with, when a button elsewhere goes straight to adding or importing
@Serializable
enum class FeedsStart { ADD, IMPORT }

data class FeedsState(
  val loading: Boolean = true,
  val offline: Boolean = false,
  val feeds: List<FeedRow> = emptyList(),
  val query: String = "",
  val openFeedId: Long? = null,
  val addressForm: AddressForm? = null,
  // a file another app opened, from reading it until its feeds are added or turned down
  val fileImport: FileImport? = null
) {
  private val matches = feeds.filter { it.feed.matches(query.trim()) }

  val openFeed: FeedRow? = feeds.find { it.feed.id == openFeedId }
  val folders: List<String> = feeds.map { it.feed }.folders()
  val broken: List<FeedRow> = matches.filter { it.error != null }

  // a broken feed is listed only once, at the top
  val sections: List<FolderSection> =
    matches
      .filter { it.error == null }
      .groupBy { it.feed.folder }
      .map { (folder, rows) -> FolderSection(folder, rows) }
      .sortedWith(compareBy(FOLDER_ORDER) { it.name })

  override fun toString(): String =
    "FeedsState(loading=$loading, offline=$offline, feeds=${feeds.size}, shown=${matches.size}, broken=${broken.size}, " +
      "openFeedId=$openFeedId, editing=${addressForm != null}, fileImport=$fileImport)"
}

private fun Feed.matches(query: String): Boolean =
  title.contains(query, ignoreCase = true) || url.contains(query, ignoreCase = true) || folder.orEmpty().contains(query, ignoreCase = true)

// count is null while the file is read, and adding is true once the user has confirmed
data class FileImport(val count: Int? = null, val adding: Boolean = false)

data class FolderSection(val name: String?, val feeds: List<FeedRow>)

data class FeedRow(val feed: Feed, val error: FetchError?, val logoUrl: String? = null)

// feed is null when adding a new one
data class AddressForm(
  val feed: Feed? = null,
  val address: String = "",
  val folder: String? = null,
  val checking: Boolean = false,
  // looking for a shared address's feeds, before the user adds one
  val lookingUp: Boolean = false,
  // the feeds that the web page at the address links to, if there's more than one
  val choices: List<SiteFeed> = emptyList(),
  val chosen: SiteFeed? = null,
  val error: AddressError? = null
) {
  val canSave: Boolean get() = address.isNotBlank() && !checking
}

sealed interface AddressError {
  data object InvalidUrl : AddressError

  data object Duplicate : AddressError

  data class Fetch(val error: FetchError) : AddressError
}

sealed class FeedsAction {
  data object Back : FeedsAction()

  data class Search(val query: String) : FeedsAction()

  data class OpenFeed(val feed: Feed) : FeedsAction()

  data object CloseFeed : FeedsAction()

  data class SetFolder(val feed: Feed, val folder: String?) : FeedsAction()

  data class RemoveFeed(val feed: Feed) : FeedsAction()

  data object UndoRemoveFeed : FeedsAction()

  data object TapAddFeed : FeedsAction()

  data class TapChangeAddress(val feed: Feed) : FeedsAction()

  data class ShareAddress(val address: String) : FeedsAction()

  data class EditAddress(val address: String) : FeedsAction()

  data class ChooseFeed(val feed: SiteFeed) : FeedsAction()

  data class EditFolder(val folder: String?) : FeedsAction()

  data object ConfirmAddress : FeedsAction()

  data object CancelAddress : FeedsAction()

  data class ImportFile(val uri: String) : FeedsAction()

  data class OpenFile(val uri: String) : FeedsAction()

  data object ConfirmImport : FeedsAction()

  data object CancelImport : FeedsAction()

  data class ExportFile(val uri: String, val title: String) : FeedsAction()
}

sealed class FeedsEffect {
  data object NavBack : FeedsEffect()

  data class ShowAdded(val title: String) : FeedsEffect()

  data class ShowRemoved(val title: String) : FeedsEffect()

  data class ShowImported(val count: Int) : FeedsEffect()

  data object ShowImportFailed : FeedsEffect()

  data class ShowImportTooLarge(val max: Int) : FeedsEffect()

  data class ShowExported(val count: Int) : FeedsEffect()

  data object ShowExportFailed : FeedsEffect()
}