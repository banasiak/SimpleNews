package com.banasiak.android.simplenews.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.banasiak.android.simplenews.R
import com.banasiak.android.simplenews.data.Feed
import com.banasiak.android.simplenews.data.FetchError
import com.banasiak.android.simplenews.data.UpdateInterval
import com.banasiak.android.simplenews.ui.theme.AppTheme
import com.banasiak.android.simplenews.ui.theme.Dimen
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
  val state by viewModel.stateFlow.collectAsStateWithLifecycle()
  val resources = LocalResources.current
  val snackbars = remember { SnackbarHostState() }

  LaunchedEffect(viewModel) {
    viewModel.effectFlow.collect { effect ->
      launch {
        when (effect) {
          SettingsEffect.NavBack -> {
            onBack()
          }
          is SettingsEffect.ShowAdded -> {
            snackbars.showSnackbar(resources.getString(R.string.added, effect.title))
          }
          is SettingsEffect.ShowRemoved -> {
            // only the latest removal can be undone
            snackbars.currentSnackbarData?.dismiss()
            val result =
              snackbars.showSnackbar(
                message = resources.getString(R.string.removed, effect.title),
                actionLabel = resources.getString(R.string.undo),
                duration = SnackbarDuration.Long
              )
            if (result == SnackbarResult.ActionPerformed) viewModel.postAction(SettingsAction.UndoRemoveFeed)
          }
          is SettingsEffect.ShowImported -> {
            snackbars.showSnackbar(
              if (effect.count == 0) {
                resources.getString(R.string.nothing_imported)
              } else {
                resources.getQuantityString(R.plurals.imported, effect.count, effect.count)
              }
            )
          }
          SettingsEffect.ShowImportFailed -> {
            snackbars.showSnackbar(resources.getString(R.string.import_failed))
          }
          is SettingsEffect.ShowExported -> {
            snackbars.showSnackbar(resources.getQuantityString(R.plurals.exported, effect.count, effect.count))
          }
          SettingsEffect.ShowExportFailed -> {
            snackbars.showSnackbar(resources.getString(R.string.export_failed))
          }
        }
      }
    }
  }
  SettingsView(state, snackbars, viewModel::postAction)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsView(
  state: SettingsState,
  snackbars: SnackbarHostState = remember { SnackbarHostState() },
  postAction: (SettingsAction) -> Unit = { }
) {
  var choosingInterval by rememberSaveable { mutableStateOf(false) }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.settings)) },
        navigationIcon = {
          IconButton(onClick = { postAction(SettingsAction.Back) }) {
            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
          }
        }
      )
    },
    snackbarHost = { SnackbarHost(snackbars) }
  ) { padding ->
    // a blank frame, rather than the default settings flashing before the saved ones load
    if (state.loading) return@Scaffold
    LazyColumn(
      contentPadding = padding,
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.fillMaxWidth()
    ) {
      item {
        Column(Modifier.widthIn(max = Dimen.maxContent)) {
          UpdateSettingsRows(state, onInterval = { choosingInterval = true }, postAction = postAction)
          FeedButtons(hasFeeds = state.folders.isNotEmpty(), postAction = postAction)
        }
      }
      state.folders.forEach { section ->
        item(key = "folder ${section.name}") { SectionTitle(section.name ?: stringResource(R.string.no_folder), small = true) }
        items(section.feeds, key = { it.feed.id }) { row -> FeedItem(row, postAction) }
      }
    }
  }
  if (choosingInterval) {
    IntervalDialog(
      selected = state.interval,
      onSelect = {
        postAction(SettingsAction.SetInterval(it))
        choosingInterval = false
      },
      onDismiss = { choosingInterval = false }
    )
  }
  state.addFeed?.let { AddFeedDialog(it, postAction) }
}

@Composable
private fun UpdateSettingsRows(state: SettingsState, onInterval: () -> Unit, postAction: (SettingsAction) -> Unit) {
  SectionTitle(stringResource(R.string.background_updates))
  ListItem(
    content = { Text(stringResource(R.string.update_interval)) },
    supportingContent = { Text(stringResource(state.interval.label())) },
    modifier = Modifier.clickable(onClick = onInterval)
  )
  val enabled = state.interval != UpdateInterval.MANUAL
  ListItem(
    content = { Text(stringResource(R.string.wifi_only)) },
    supportingContent = { Text(stringResource(R.string.wifi_only_summary)) },
    trailingContent = { Switch(checked = state.wifiOnly, onCheckedChange = null, enabled = enabled) },
    modifier =
      Modifier.toggleable(
        value = state.wifiOnly,
        enabled = enabled,
        role = Role.Switch,
        onValueChange = { postAction(SettingsAction.SetWifiOnly(it)) }
      )
  )
}

@Composable
private fun FeedButtons(hasFeeds: Boolean, postAction: (SettingsAction) -> Unit) {
  val fileName = stringResource(R.string.opml_file_name)
  val title = stringResource(R.string.opml_title)
  val importer =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      uri?.let { postAction(SettingsAction.ImportFile(it.toString())) }
    }
  // the generic type, because the picker adds ".xml" to the file name for an XML type
  val exporter =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
      uri?.let { postAction(SettingsAction.ExportFile(it.toString(), title)) }
    }

  SectionTitle(stringResource(R.string.feeds))
  Row(
    horizontalArrangement = Arrangement.spacedBy(Dimen.small),
    modifier = Modifier.padding(horizontal = Dimen.medium)
  ) {
    OutlinedButton(onClick = { postAction(SettingsAction.TapAddFeed) }) { Text(stringResource(R.string.add)) }
    // Android knows no type for OPML, so the picker has to offer every file
    OutlinedButton(onClick = { importer.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.import_opml)) }
    OutlinedButton(onClick = { exporter.launch(fileName) }, enabled = hasFeeds) { Text(stringResource(R.string.export_opml)) }
  }
}

@Composable
private fun SectionTitle(text: String, small: Boolean = false) {
  Text(
    text = text,
    style = if (small) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
    color = if (small) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
    modifier =
      Modifier
        .widthIn(max = Dimen.maxContent)
        .fillMaxWidth()
        .padding(start = Dimen.medium, end = Dimen.medium, top = Dimen.medium, bottom = Dimen.small)
        .semantics { heading() }
  )
}

@Composable
private fun FeedItem(row: FeedRow, postAction: (SettingsAction) -> Unit) {
  ListItem(
    content = { Text(row.feed.title) },
    supportingContent = {
      Column {
        Text(row.feed.url, maxLines = 1, overflow = TextOverflow.Ellipsis)
        row.error?.let { Text(stringResource(it.feedMessage()), color = MaterialTheme.colorScheme.error) }
      }
    },
    trailingContent = {
      IconButton(onClick = { postAction(SettingsAction.RemoveFeed(row.feed)) }) {
        Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.remove_feed, row.feed.title))
      }
    },
    modifier = Modifier.widthIn(max = Dimen.maxContent)
  )
}

@Composable
private fun IntervalDialog(selected: UpdateInterval, onSelect: (UpdateInterval) -> Unit, onDismiss: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.update_interval)) },
    text = {
      Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
        UpdateInterval.entries.forEach { interval ->
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimen.medium),
            modifier =
              Modifier
                .fillMaxWidth()
                .selectable(selected = interval == selected, role = Role.RadioButton, onClick = { onSelect(interval) })
                .padding(vertical = Dimen.medium)
          ) {
            RadioButton(selected = interval == selected, onClick = null)
            Text(stringResource(interval.label()), style = MaterialTheme.typography.bodyLarge)
          }
        }
      }
    },
    confirmButton = { },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
  )
}

@Composable
private fun AddFeedDialog(form: AddFeedState, postAction: (SettingsAction) -> Unit) {
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  val canAdd = form.address.isNotBlank() && !form.checking
  AlertDialog(
    onDismissRequest = { postAction(SettingsAction.CancelAddFeed) },
    title = { Text(stringResource(R.string.add_feed)) },
    text = {
      OutlinedTextField(
        value = form.address,
        onValueChange = { postAction(SettingsAction.EditAddress(it)) },
        label = { Text(stringResource(R.string.feed_address)) },
        singleLine = true,
        readOnly = form.checking,
        isError = form.error != null,
        supportingText = form.error?.let { { Text(stringResource(it.message())) } },
        trailingIcon = if (form.checking) ({ CircularProgressIndicator(Modifier.size(Dimen.large)) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (canAdd) postAction(SettingsAction.ConfirmAddFeed) }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus)
      )
    },
    confirmButton = {
      TextButton(onClick = { postAction(SettingsAction.ConfirmAddFeed) }, enabled = canAdd) { Text(stringResource(R.string.add)) }
    },
    dismissButton = {
      TextButton(onClick = { postAction(SettingsAction.CancelAddFeed) }) { Text(stringResource(R.string.cancel)) }
    }
  )
}

@StringRes
private fun UpdateInterval.label(): Int =
  when (this) {
    UpdateInterval.MANUAL -> R.string.interval_manual
    UpdateInterval.MINUTES_30 -> R.string.interval_30_minutes
    UpdateInterval.HOUR_1 -> R.string.interval_1_hour
    UpdateInterval.HOURS_4 -> R.string.interval_4_hours
    UpdateInterval.HOURS_8 -> R.string.interval_8_hours
    UpdateInterval.HOURS_16 -> R.string.interval_16_hours
    UpdateInterval.HOURS_24 -> R.string.interval_24_hours
  }

@StringRes
private fun FetchError.feedMessage(): Int =
  when (this) {
    FetchError.OFFLINE -> R.string.feed_error_offline
    FetchError.NOT_FOUND -> R.string.feed_error_not_found
    FetchError.SERVER -> R.string.feed_error_server
    FetchError.TOO_LARGE -> R.string.feed_error_too_large
    FetchError.NOT_A_FEED -> R.string.feed_error_not_a_feed
  }

@StringRes
private fun AddFeedError.message(): Int =
  when (this) {
    AddFeedError.INVALID_URL -> R.string.add_error_invalid_url
    AddFeedError.DUPLICATE -> R.string.add_error_duplicate
    AddFeedError.OFFLINE -> R.string.add_error_offline
    AddFeedError.NOT_FOUND -> R.string.add_error_not_found
    AddFeedError.SERVER -> R.string.add_error_server
    AddFeedError.TOO_LARGE -> R.string.add_error_too_large
    AddFeedError.NOT_A_FEED -> R.string.add_error_not_a_feed
  }

@PreviewLightDark
@Composable
private fun SettingsPreview() {
  AppTheme {
    SettingsView(
      SettingsState(
        loading = false,
        folders =
          listOf(
            FolderSection(
              "Tech News",
              listOf(
                FeedRow(Feed(1, "https://example.com/feed", "Example News"), null),
                FeedRow(Feed(2, "https://example.org/rss", "Another Example"), FetchError.NOT_FOUND)
              )
            )
          )
      )
    )
  }
}