package com.banasiak.android.simplenews.feeds

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.banasiak.android.simplenews.R
import com.banasiak.android.simplenews.data.Feed
import com.banasiak.android.simplenews.data.FetchError
import com.banasiak.android.simplenews.ui.FeedLogo
import com.banasiak.android.simplenews.ui.GroupItem
import com.banasiak.android.simplenews.ui.GroupTitle
import com.banasiak.android.simplenews.ui.theme.AppTheme
import com.banasiak.android.simplenews.ui.theme.Dimen
import kotlinx.coroutines.launch

@Composable
fun FeedsScreen(viewModel: FeedsViewModel, onBack: () -> Unit) {
  val state by viewModel.stateFlow.collectAsStateWithLifecycle()
  val resources = LocalResources.current
  val snackbars = remember { SnackbarHostState() }

  LaunchedEffect(viewModel) {
    viewModel.effectFlow.collect { effect ->
      launch {
        when (effect) {
          FeedsEffect.NavBack -> {
            onBack()
          }
          is FeedsEffect.ShowAdded -> {
            snackbars.showSnackbar(resources.getString(R.string.added, effect.title))
          }
          is FeedsEffect.ShowRemoved -> {
            // only the latest removal can be undone
            snackbars.currentSnackbarData?.dismiss()
            val result =
              snackbars.showSnackbar(
                message = resources.getString(R.string.removed, effect.title),
                actionLabel = resources.getString(R.string.undo),
                duration = SnackbarDuration.Long
              )
            if (result == SnackbarResult.ActionPerformed) viewModel.postAction(FeedsAction.UndoRemoveFeed)
          }
          is FeedsEffect.ShowImported -> {
            snackbars.showSnackbar(
              if (effect.count == 0) {
                resources.getString(R.string.nothing_imported)
              } else {
                resources.getQuantityString(R.plurals.imported, effect.count, effect.count)
              }
            )
          }
          FeedsEffect.ShowImportFailed -> {
            snackbars.showSnackbar(resources.getString(R.string.import_failed))
          }
          is FeedsEffect.ShowExported -> {
            snackbars.showSnackbar(resources.getQuantityString(R.plurals.exported, effect.count, effect.count))
          }
          FeedsEffect.ShowExportFailed -> {
            snackbars.showSnackbar(resources.getString(R.string.export_failed))
          }
        }
      }
    }
  }
  FeedsView(state, snackbars, viewModel::postAction)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedsView(
  state: FeedsState,
  snackbars: SnackbarHostState = remember { SnackbarHostState() },
  postAction: (FeedsAction) -> Unit = { }
) {
  Scaffold(
    // around the whole screen, so the keyboard can't cover the snackbar and its Undo
    modifier = Modifier.imePadding(),
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.feeds)) },
        navigationIcon = {
          IconButton(onClick = { postAction(FeedsAction.Back) }) {
            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
          }
        },
        actions = { if (state.feeds.isNotEmpty()) FeedsMenu(postAction) }
      )
    },
    floatingActionButton = {
      if (state.feeds.isNotEmpty() && state.query.isBlank()) {
        ExtendedFloatingActionButton(
          text = { Text(stringResource(R.string.add_feed)) },
          // screen readers read the icon here, and skip the text
          icon = { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_feed)) },
          onClick = { postAction(FeedsAction.TapAddFeed) }
        )
      }
    },
    snackbarHost = { SnackbarHost(snackbars) }
  ) { padding ->
    if (state.loading) return@Scaffold
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier =
        Modifier
          .fillMaxSize()
          .padding(top = padding.calculateTopPadding())
    ) {
      if (state.feeds.isEmpty()) {
        NoFeeds(postAction)
      } else {
        SearchField(state.query, postAction)
        FeedList(state, padding.calculateBottomPadding(), postAction)
      }
    }
  }
  state.openFeed?.let { FeedSheet(it, state.folders, postAction) }
  state.addressForm?.let { AddressDialog(it, state.folders, postAction) }
}

@Composable
private fun SearchField(query: String, postAction: (FeedsAction) -> Unit) {
  val focusManager = LocalFocusManager.current
  TextField(
    value = query,
    onValueChange = { postAction(FeedsAction.Search(it)) },
    placeholder = { Text(stringResource(R.string.search_feeds)) },
    leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
    singleLine = true,
    shape = CircleShape,
    colors =
      TextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent
      ),
    trailingIcon =
      if (query.isNotEmpty()) {
        {
          IconButton(onClick = { postAction(FeedsAction.Search("")) }) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear_search))
          }
        }
      } else {
        null
      },
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
    modifier =
      Modifier
        .widthIn(max = Dimen.maxContent)
        .fillMaxWidth()
        .padding(start = Dimen.medium, end = Dimen.medium, bottom = Dimen.small)
  )
}

@Composable
private fun FeedList(state: FeedsState, bottomPadding: Dp, postAction: (FeedsAction) -> Unit) {
  LazyColumn(
    contentPadding = PaddingValues(bottom = bottomPadding + Dimen.fabClearance),
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier.fillMaxSize()
  ) {
    if (state.offline) item(key = "offline") { Note(stringResource(R.string.feeds_offline)) }
    if (state.broken.isEmpty() && state.sections.isEmpty()) {
      item(key = "no match") { Note(stringResource(R.string.no_matching_feeds)) }
    }
    if (state.broken.isNotEmpty()) {
      item(key = "broken") {
        GroupTitle(stringResource(R.string.needs_attention), Modifier.animateItem(), MaterialTheme.colorScheme.error)
      }
      feedItems(state.broken, postAction)
    }
    state.sections.forEach { section ->
      item(
        key =
          section.name?.let {
            "folder $it"
          } ?: "no folder"
      ) { GroupTitle(section.name ?: stringResource(R.string.no_folder), Modifier.animateItem()) }
      feedItems(section.feeds, postAction)
    }
  }
}

private fun LazyListScope.feedItems(rows: List<FeedRow>, postAction: (FeedsAction) -> Unit) {
  itemsIndexed(rows, key = { _, row -> row.feed.id }, contentType = { _, _ -> "feed" }) { index, row ->
    val focusManager = LocalFocusManager.current
    GroupItem(
      title = row.feed.title,
      index = index,
      count = rows.size,
      supporting = row.error?.let { stringResource(it.message()) },
      supportingColor = MaterialTheme.colorScheme.error,
      leading = { FeedLogo(row.feed.title, row.logoUrl, Dimen.logoMedium) },
      action =
        Modifier.clickable {
          // or the keyboard would come back when the details close
          focusManager.clearFocus()
          postAction(FeedsAction.OpenFeed(row.feed))
        },
      modifier = Modifier.animateItem()
    )
  }
}

@Composable
private fun rememberImporter(postAction: (FeedsAction) -> Unit): () -> Unit {
  val launcher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      uri?.let { postAction(FeedsAction.ImportFile(it.toString())) }
    }
  // Android knows no type for OPML, so the picker has to offer every file
  return { launcher.launch(arrayOf("*/*")) }
}

@Composable
private fun FeedsMenu(postAction: (FeedsAction) -> Unit) {
  var open by remember { mutableStateOf(false) }
  val fileName = stringResource(R.string.opml_file_name)
  val title = stringResource(R.string.opml_title)
  val import = rememberImporter(postAction)
  // the generic type, because the picker adds ".xml" to the file name for an XML type
  val exporter =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
      uri?.let { postAction(FeedsAction.ExportFile(it.toString(), title)) }
    }

  Box {
    IconButton(onClick = { open = true }) {
      Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more_options))
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
      DropdownMenuItem(
        text = { Text(stringResource(R.string.import_opml)) },
        onClick = {
          open = false
          import()
        }
      )
      DropdownMenuItem(
        text = { Text(stringResource(R.string.export_opml)) },
        onClick = {
          open = false
          exporter.launch(fileName)
        }
      )
    }
  }
}

@Composable
private fun NoFeeds(postAction: (FeedsAction) -> Unit) {
  val import = rememberImporter(postAction)
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(Dimen.medium, Alignment.CenterVertically),
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Dimen.large)
  ) {
    Text(stringResource(R.string.no_feeds), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    Button(onClick = { postAction(FeedsAction.TapAddFeed) }) { Text(stringResource(R.string.add_feed)) }
    OutlinedButton(onClick = import) { Text(stringResource(R.string.import_opml)) }
  }
}

@Composable
private fun Note(text: String) {
  Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.widthIn(max = Dimen.maxContent).fillMaxWidth().padding(horizontal = Dimen.large, vertical = Dimen.medium)
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedSheet(row: FeedRow, folders: List<String>, postAction: (FeedsAction) -> Unit) {
  var choosingFolder by rememberSaveable { mutableStateOf(false) }
  val feed = row.feed
  val sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
  val scope = rememberCoroutineScope()

  ModalBottomSheet(onDismissRequest = { postAction(FeedsAction.CloseFeed) }, sheetState = sheetState) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = Dimen.medium)) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(Dimen.medium),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = Dimen.large, end = Dimen.large, bottom = Dimen.large)
      ) {
        FeedLogo(feed.title, row.logoUrl, Dimen.logoLarge)
        Column {
          Text(feed.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
          row.error?.let {
            Text(stringResource(it.message()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
          }
        }
      }
      GroupItem(
        title = stringResource(R.string.address),
        index = 0,
        count = 2,
        supporting = feed.url,
        leading = { Icon(painterResource(R.drawable.ic_link), contentDescription = null) },
        action = Modifier.clickable { postAction(FeedsAction.TapChangeAddress(feed)) }
      )
      GroupItem(
        title = stringResource(R.string.folder),
        index = 1,
        count = 2,
        supporting = feed.folder ?: stringResource(R.string.no_folder),
        leading = { Icon(painterResource(R.drawable.ic_folder), contentDescription = null) },
        action = Modifier.clickable { choosingFolder = true }
      )
      Spacer(Modifier.height(Dimen.medium))
      GroupItem(
        title = stringResource(R.string.remove_feed),
        index = 0,
        count = 1,
        titleColor = MaterialTheme.colorScheme.error,
        leading = {
          Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = MaterialTheme.colorScheme.error)
        },
        action =
          Modifier.clickable {
            scope.launch { sheetState.hide() }.invokeOnCompletion { postAction(FeedsAction.RemoveFeed(feed)) }
          }
      )
    }
  }
  if (choosingFolder) {
    FolderDialog(
      selected = feed.folder,
      folders = folders,
      onSelect = {
        postAction(FeedsAction.SetFolder(feed, it))
        choosingFolder = false
      },
      onDismiss = { choosingFolder = false }
    )
  }
}

@Composable
private fun FolderDialog(selected: String?, folders: List<String>, onSelect: (String?) -> Unit, onDismiss: () -> Unit) {
  var naming by rememberSaveable { mutableStateOf(false) }
  var name by rememberSaveable { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(if (naming) R.string.new_folder else R.string.folder)) },
    text = {
      if (naming) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text(stringResource(R.string.folder_name)) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
          keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onSelect(name) }),
          modifier = Modifier.fillMaxWidth().focusRequester(focus)
        )
      } else {
        Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
          (listOf(null) + folders).forEach { folder ->
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(Dimen.medium),
              modifier =
                Modifier
                  .fillMaxWidth()
                  .selectable(selected = folder == selected, role = Role.RadioButton, onClick = { onSelect(folder) })
                  .padding(vertical = Dimen.medium)
            ) {
              RadioButton(selected = folder == selected, onClick = null)
              Text(folder ?: stringResource(R.string.no_folder), style = MaterialTheme.typography.bodyLarge)
            }
          }
        }
      }
    },
    confirmButton = {
      if (naming) {
        TextButton(onClick = { onSelect(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) }
      } else {
        TextButton(onClick = { naming = true }) { Text(stringResource(R.string.new_folder)) }
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
  )
}

@Composable
private fun AddressDialog(form: AddressForm, folders: List<String>, postAction: (FeedsAction) -> Unit) {
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  var choosingFolder by rememberSaveable { mutableStateOf(false) }
  val adding = form.feed == null
  val canSave = form.address.isNotBlank() && !form.checking
  AlertDialog(
    onDismissRequest = { postAction(FeedsAction.CancelAddress) },
    title = { Text(stringResource(if (adding) R.string.add_feed else R.string.change_address)) },
    text = {
      Column(
        verticalArrangement = Arrangement.spacedBy(Dimen.medium),
        modifier = Modifier.verticalScroll(rememberScrollState())
      ) {
        OutlinedTextField(
          value = form.address,
          onValueChange = { postAction(FeedsAction.EditAddress(it)) },
          label = { Text(stringResource(R.string.feed_address)) },
          singleLine = true,
          readOnly = form.checking,
          isError = form.error != null,
          supportingText = form.error?.let { { Text(stringResource(it.message())) } },
          trailingIcon = if (form.checking) ({ CircularProgressIndicator(Modifier.size(Dimen.large)) }) else null,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
          keyboardActions = KeyboardActions(onDone = { if (canSave) postAction(FeedsAction.ConfirmAddress) }),
          modifier = Modifier.fillMaxWidth().focusRequester(focus)
        )
        if (adding) {
          FolderField(form.folder, enabled = !form.checking) { choosingFolder = true }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = {
        postAction(FeedsAction.ConfirmAddress)
      }, enabled = canSave) { Text(stringResource(if (adding) R.string.add else R.string.save)) }
    },
    dismissButton = {
      TextButton(onClick = { postAction(FeedsAction.CancelAddress) }) { Text(stringResource(R.string.cancel)) }
    }
  )
  if (choosingFolder) {
    FolderDialog(
      selected = form.folder,
      // a folder made for this feed isn't in the list yet
      folders = (folders + listOfNotNull(form.folder)).distinct(),
      onSelect = {
        postAction(FeedsAction.EditFolder(it))
        choosingFolder = false
      },
      onDismiss = { choosingFolder = false }
    )
  }
}

// looks like the text field above it, but opens the folder list
@Composable
private fun FolderField(folder: String?, enabled: Boolean, onClick: () -> Unit) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = OutlinedTextFieldDefaults.shape,
    color = Color.Transparent,
    border = BorderStroke(OutlinedTextFieldDefaults.UnfocusedBorderThickness, MaterialTheme.colorScheme.outline),
    modifier = Modifier.semantics { role = Role.DropdownList }
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.fillMaxWidth().padding(start = Dimen.medium, end = Dimen.small, top = Dimen.small, bottom = Dimen.small)
    ) {
      Column(Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.folder),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
          text = folder ?: stringResource(R.string.no_folder),
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurface
        )
      }
      Icon(painterResource(R.drawable.ic_drop_down), contentDescription = null)
    }
  }
}

@StringRes
private fun FetchError.message(): Int =
  when (this) {
    FetchError.OFFLINE -> R.string.feed_error_offline
    FetchError.NOT_FOUND -> R.string.feed_error_not_found
    FetchError.SERVER -> R.string.feed_error_server
    FetchError.TOO_LARGE -> R.string.feed_error_too_large
    FetchError.NOT_A_FEED -> R.string.feed_error_not_a_feed
  }

@StringRes
private fun AddressError.message(): Int =
  when (this) {
    AddressError.INVALID_URL -> R.string.add_error_invalid_url
    AddressError.DUPLICATE -> R.string.add_error_duplicate
    AddressError.OFFLINE -> R.string.add_error_offline
    AddressError.NOT_FOUND -> R.string.add_error_not_found
    AddressError.SERVER -> R.string.add_error_server
    AddressError.TOO_LARGE -> R.string.add_error_too_large
    AddressError.NOT_A_FEED -> R.string.add_error_not_a_feed
  }

@PreviewLightDark
@Composable
private fun FeedsPreview() {
  AppTheme {
    FeedsView(
      FeedsState(
        loading = false,
        feeds =
          listOf(
            FeedRow(Feed(1, "https://example.com/feed", "Example News", folder = "Tech News"), null),
            FeedRow(Feed(2, "https://example.org/rss", "Another Example"), FetchError.NOT_FOUND)
          )
      )
    )
  }
}