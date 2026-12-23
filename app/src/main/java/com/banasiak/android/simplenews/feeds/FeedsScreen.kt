package com.banasiak.android.simplenews.feeds

import android.content.res.Resources
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.banasiak.android.simplenews.R
import com.banasiak.android.simplenews.data.FOLDER_ORDER
import com.banasiak.android.simplenews.data.Feed
import com.banasiak.android.simplenews.data.FetchError
import com.banasiak.android.simplenews.ui.BackButton
import com.banasiak.android.simplenews.ui.CollapsingTopBar
import com.banasiak.android.simplenews.ui.FeedLogo
import com.banasiak.android.simplenews.ui.GroupItem
import com.banasiak.android.simplenews.ui.GroupTitle
import com.banasiak.android.simplenews.ui.NoFeeds
import com.banasiak.android.simplenews.ui.SectionLabel
import com.banasiak.android.simplenews.ui.showUndo
import com.banasiak.android.simplenews.ui.theme.AppTheme
import com.banasiak.android.simplenews.ui.theme.Dimen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import kotlin.time.Duration.Companion.milliseconds

/** [start] opens the add sheet or the file picker when the screen first shows, for a button elsewhere that says so. */
@Composable
fun FeedsScreen(viewModel: FeedsViewModel, start: FeedsStart?, onBack: () -> Unit) {
  val state by viewModel.stateFlow.collectAsStateWithLifecycle()
  val resources = LocalResources.current
  val snackbars = remember { SnackbarHostState() }

  // saved, so it isn't done again after a rotation or a return from another screen
  var started by rememberSaveable { mutableStateOf(false) }
  val import = rememberImporter(viewModel::postAction)
  LaunchedEffect(Unit) {
    if (started) return@LaunchedEffect
    started = true
    when (start) {
      FeedsStart.ADD -> viewModel.postAction(FeedsAction.TapAddFeed)
      FeedsStart.IMPORT -> import()
      null -> Unit
    }
  }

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
            val message = resources.getString(R.string.removed, effect.title)
            if (snackbars.showUndo(message, resources.getString(R.string.undo))) viewModel.postAction(FeedsAction.UndoRemoveFeed)
          }
          is FeedsEffect.ShowImported, FeedsEffect.ShowImportFailed, is FeedsEffect.ShowImportTooLarge -> {
            resources.importMessage(effect)?.let { snackbars.showSnackbar(it) }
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
  var snackbarHeight by remember { mutableIntStateOf(0) }
  val lift = animateIntAsState((snackbarHeight - with(LocalDensity.current) { Dimen.snackbarMargin.roundToPx() }).coerceAtLeast(0))

  val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
  Scaffold(
    // around the whole screen, so the keyboard can't cover the snackbar and its Undo
    modifier = Modifier.imePadding().nestedScroll(scrollBehavior.nestedScrollConnection),
    topBar = {
      CollapsingTopBar(
        title = stringResource(R.string.feeds),
        scrollBehavior = scrollBehavior,
        navigationIcon = { BackButton { postAction(FeedsAction.Back) } },
        actions = { if (state.feeds.isNotEmpty()) FeedsMenu(postAction) },
        below = {
          if (!state.loading && state.feeds.isNotEmpty()) {
            SearchField(state.query, postAction, Modifier.align(Alignment.CenterHorizontally))
          }
        }
      )
    },
    floatingActionButton = {
      if (state.feeds.isNotEmpty() && state.query.isBlank()) {
        ExtendedFloatingActionButton(
          text = { Text(stringResource(R.string.add_feed)) },
          // screen readers read the icon here, and skip the text
          icon = { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_feed)) },
          onClick = { postAction(FeedsAction.TapAddFeed) },
          modifier = Modifier.offset { IntOffset(0, -lift.value) }
        )
      }
    }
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
        val import = rememberImporter(postAction)
        NoFeeds(onAdd = { postAction(FeedsAction.TapAddFeed) }, onImport = import)
      } else {
        FeedList(state, padding.calculateBottomPadding(), postAction)
      }
    }
    Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
      // here rather than in the Scaffold's slot, which would put it above the floating button
      SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).onSizeChanged { snackbarHeight = it.height })
    }
  }
  state.openFeed?.let { FeedSheet(it, state.folders, postAction) }
  state.addressForm?.let { form ->
    if (form.feed == null) AddSheet(form, state.folders, postAction) else AddressDialog(form, postAction)
  }
}

@Composable
private fun SearchField(query: String, postAction: (FeedsAction) -> Unit, modifier: Modifier = Modifier) {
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
      modifier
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
  val feed = row.feed
  // a folder goes away with its last feed, but stays on offer here in case this feed left it by mistake
  val offered = remember(feed.id) { folders }
  val sheetState = rememberExpandedSheetState()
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
          SheetTitle(feed.title)
          row.error?.let {
            Text(stringResource(it.message()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
          }
        }
      }
      GroupItem(
        title = stringResource(R.string.address),
        index = 0,
        count = 1,
        supporting = feed.url,
        leading = { Icon(painterResource(R.drawable.ic_link), contentDescription = null) },
        action = Modifier.clickable { postAction(FeedsAction.TapChangeAddress(feed)) }
      )
      GroupTitle(stringResource(R.string.folder))
      FolderChips(
        selected = feed.folder,
        folders = offered + folders,
        onSelect = { postAction(FeedsAction.SetFolder(feed, it)) },
        modifier = Modifier.padding(horizontal = Dimen.medium)
      )
      Button(
        onClick = { scope.launch { sheetState.hide() }.invokeOnCompletion { postAction(FeedsAction.RemoveFeed(feed)) } },
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
          ),
        modifier = Modifier.fillMaxWidth().padding(start = Dimen.medium, end = Dimen.medium, top = Dimen.large)
      ) {
        Icon(painterResource(R.drawable.ic_delete), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(stringResource(R.string.remove_feed))
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderChips(
  selected: String?,
  folders: List<String>,
  onSelect: (String?) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true
) {
  var naming by rememberSaveable { mutableStateOf(false) }
  // a folder that was just made may not be in the list yet
  val names = (folders + listOfNotNull(selected)).distinct().sortedWith(FOLDER_ORDER)

  Column(modifier) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimen.small), modifier = Modifier.selectableGroup()) {
      (listOf(null) + names).forEach { folder ->
        FilterChip(
          selected = folder == selected,
          enabled = enabled,
          onClick = {
            naming = false
            onSelect(folder)
          },
          label = { Text(folder ?: stringResource(R.string.no_folder)) },
          leadingIcon = if (folder == selected) ({ ChipIcon(R.drawable.ic_check) }) else null,
          modifier = Modifier.semantics { role = Role.RadioButton }
        )
      }
      if (!naming) {
        AssistChip(
          enabled = enabled,
          onClick = { naming = true },
          label = { Text(stringResource(R.string.new_folder)) },
          leadingIcon = { ChipIcon(R.drawable.ic_add) }
        )
      }
    }
    if (naming) {
      NewFolderField(
        enabled = enabled,
        onSave = {
          naming = false
          onSelect(it)
        }
      )
    }
  }
}

@Composable
private fun ChipIcon(@DrawableRes icon: Int) {
  Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
}

@Composable
private fun NewFolderField(enabled: Boolean, onSave: (String) -> Unit) {
  var name by rememberSaveable { mutableStateOf("") }
  val focus = rememberFocusOnShow()
  OutlinedTextField(
    value = name,
    onValueChange = { name = it },
    enabled = enabled,
    label = { Text(stringResource(R.string.folder_name)) },
    singleLine = true,
    trailingIcon = {
      IconButton(onClick = { onSave(name) }, enabled = enabled && name.isNotBlank()) {
        Icon(painterResource(R.drawable.ic_check), stringResource(R.string.save))
      }
    },
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
    keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onSave(name) }),
    modifier = Modifier.fillMaxWidth().focusRequester(focus)
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddSheet(form: AddressForm, folders: List<String>, postAction: (FeedsAction) -> Unit) {
  val keyboard = LocalSoftwareKeyboardController.current
  ModalBottomSheet(
    onDismissRequest = { postAction(FeedsAction.CancelAddress) },
    sheetState = rememberExpandedSheetState()
  ) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = Dimen.large, end = Dimen.large, bottom = Dimen.medium)) {
      SheetTitle(stringResource(R.string.add_feed), Modifier.padding(bottom = Dimen.medium))
      // an address that came from another app is ready to add, so the keyboard would only be in the way
      AddressField(form, stringResource(R.string.feed_address), postAction, focused = remember { form.address.isEmpty() })
      FeedChoices(form, postAction)
      SectionLabel(stringResource(R.string.folder), Modifier.padding(top = Dimen.medium, bottom = Dimen.small))
      FolderChips(
        selected = form.folder,
        folders = folders,
        onSelect = { postAction(FeedsAction.EditFolder(it)) },
        enabled = !form.checking
      )
      Button(
        onClick = {
          keyboard?.hide()
          postAction(FeedsAction.ConfirmAddress)
        },
        enabled = form.canSave,
        modifier = Modifier.fillMaxWidth().padding(top = Dimen.medium)
      ) { Text(stringResource(R.string.add)) }
    }
  }
}

@Composable
private fun AddressDialog(form: AddressForm, postAction: (FeedsAction) -> Unit) {
  AlertDialog(
    onDismissRequest = { postAction(FeedsAction.CancelAddress) },
    title = { Text(stringResource(R.string.change_address)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState())) {
        AddressField(form, stringResource(R.string.address), postAction)
        FeedChoices(form, postAction)
      }
    },
    confirmButton = {
      TextButton(onClick = { postAction(FeedsAction.ConfirmAddress) }, enabled = form.canSave) { Text(stringResource(R.string.save)) }
    },
    dismissButton = {
      TextButton(onClick = { postAction(FeedsAction.CancelAddress) }) { Text(stringResource(R.string.cancel)) }
    }
  )
}

@Composable
private fun AddressField(form: AddressForm, label: String, postAction: (FeedsAction) -> Unit, focused: Boolean = true) {
  val focus = rememberFocusOnShow(focused)
  OutlinedTextField(
    value = form.address,
    onValueChange = { postAction(FeedsAction.EditAddress(it)) },
    label = { Text(label) },
    singleLine = true,
    readOnly = form.checking,
    isError = form.error != null,
    supportingText = form.error?.let { { Text(stringResource(it.message())) } },
    trailingIcon = if (form.checking || form.lookingUp) ({ CircularProgressIndicator(Modifier.size(Dimen.large)) }) else null,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
    keyboardActions =
      KeyboardActions(
        onDone = {
          // closes the keyboard, which can cover the error in landscape
          defaultKeyboardAction(ImeAction.Done)
          if (form.canSave) postAction(FeedsAction.ConfirmAddress)
        }
      ),
    modifier = Modifier.fillMaxWidth().focusRequester(focus)
  )
}

@Composable
private fun FeedChoices(form: AddressForm, postAction: (FeedsAction) -> Unit) {
  if (form.choices.isEmpty()) return
  // it can cover the list, and the dialog's buttons
  val keyboard = LocalSoftwareKeyboardController.current
  LaunchedEffect(form.choices) { keyboard?.hide() }
  Column(Modifier.selectableGroup()) {
    SectionLabel(stringResource(R.string.choose_feed), Modifier.padding(top = Dimen.medium, bottom = Dimen.small))
    form.choices.forEach { feed ->
      val selected = feed == form.chosen
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimen.medium),
        modifier =
          Modifier
            .fillMaxWidth()
            .selectable(
              selected = selected,
              enabled = !form.checking,
              role = Role.RadioButton,
              onClick = { postAction(FeedsAction.ChooseFeed(feed)) }
            ).padding(vertical = Dimen.small)
      ) {
        RadioButton(selected = selected, onClick = null, enabled = !form.checking)
        Column {
          if (feed.title.isNotEmpty()) Text(feed.title, style = MaterialTheme.typography.bodyLarge)
          Text(feed.url, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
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
    FetchError.TOO_SLOW -> R.string.feed_error_too_slow
  }

// worded for adding now, where a feed's own error is about its last update
@StringRes
private fun AddressError.message(): Int =
  when (this) {
    AddressError.InvalidUrl -> {
      R.string.add_error_invalid_url
    }
    AddressError.Duplicate -> {
      R.string.add_error_duplicate
    }
    is AddressError.Fetch -> {
      when (error) {
        FetchError.OFFLINE -> R.string.add_error_offline
        FetchError.NOT_FOUND -> R.string.add_error_not_found
        FetchError.SERVER -> R.string.add_error_server
        FetchError.TOO_LARGE -> R.string.add_error_too_large
        FetchError.NOT_A_FEED -> R.string.add_error_not_a_feed
        FetchError.TOO_SLOW -> R.string.add_error_too_slow
      }
    }
  }

// skips the half-open position, so the sheet always opens fully
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberExpandedSheetState() =
  rememberBottomSheetState(
    SheetValue.Hidden,
    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
  )

@Composable
private fun SheetTitle(text: String, modifier: Modifier = Modifier) {
  Text(text, style = MaterialTheme.typography.titleLarge, modifier = modifier.semantics { heading() })
}

// returns a requester for a field that takes the focus when it first shows, if [enabled]
@Composable
private fun rememberFocusOnShow(enabled: Boolean = true): FocusRequester {
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { if (enabled) focus.requestFocus() }
  return focus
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

/** Returns what an import's [effect] tells the user, or null if it isn't about an import. */
internal fun Resources.importMessage(effect: FeedsEffect): String? =
  when (effect) {
    is FeedsEffect.ShowImported -> {
      if (effect.count == 0) getString(R.string.nothing_imported) else getQuantityString(R.plurals.imported, effect.count, effect.count)
    }
    FeedsEffect.ShowImportFailed -> {
      getString(R.string.import_failed)
    }
    is FeedsEffect.ShowImportTooLarge -> {
      getString(R.string.import_too_large, NumberFormat.getIntegerInstance().format(effect.max))
    }
    else -> {
      null
    }
  }

// Import is enabled a moment after the question appears, so taps that were already landing on
// the screen can't answer it
@Composable
internal fun ImportDialog(fileImport: FileImport, postAction: (FeedsAction) -> Unit, onCancel: () -> Unit) {
  val count = fileImport.count
  var ready by remember { mutableStateOf(false) }
  LaunchedEffect(count) {
    ready = false
    if (count != null) {
      delay(IMPORT_DELAY)
      ready = true
    }
  }
  val cancel = {
    postAction(FeedsAction.CancelImport)
    onCancel()
  }
  AlertDialog(
    onDismissRequest = { if (!fileImport.adding) cancel() },
    title = { Text(stringResource(R.string.import_feeds)) },
    text = {
      Text(
        when {
          count == null -> stringResource(R.string.reading_file)
          fileImport.adding -> stringResource(R.string.adding_feeds)
          else -> pluralStringResource(R.plurals.import_prompt, count, count)
        }
      )
    },
    confirmButton = {
      TextButton(onClick = { postAction(FeedsAction.ConfirmImport) }, enabled = ready && !fileImport.adding) {
        Text(stringResource(R.string.import_action))
      }
    },
    dismissButton = { TextButton(onClick = cancel, enabled = !fileImport.adding) { Text(stringResource(R.string.cancel)) } }
  )
}

private val IMPORT_DELAY = 700.milliseconds