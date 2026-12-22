package com.banasiak.android.simplenews.settings

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.banasiak.android.simplenews.R
import com.banasiak.android.simplenews.data.UpdateInterval
import com.banasiak.android.simplenews.extensions.openInCustomTab
import com.banasiak.android.simplenews.extensions.startOtherApp
import com.banasiak.android.simplenews.ui.BackButton
import com.banasiak.android.simplenews.ui.GroupCard
import com.banasiak.android.simplenews.ui.GroupItem
import com.banasiak.android.simplenews.ui.GroupTitle
import com.banasiak.android.simplenews.ui.LinkRow
import com.banasiak.android.simplenews.ui.ResumeEffect
import com.banasiak.android.simplenews.ui.theme.AppTheme
import com.banasiak.android.simplenews.ui.theme.Dimen

private val MIN_LABEL_SIZE = 8.sp
private const val FADE_MILLIS = 300

@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onBack: () -> Unit, onFeeds: () -> Unit) {
  val state by viewModel.stateFlow.collectAsStateWithLifecycle()
  val context = LocalContext.current

  LaunchedEffect(viewModel) {
    viewModel.effectFlow.collect { effect ->
      when (effect) {
        SettingsEffect.NavBack -> onBack()
        SettingsEffect.ToFeeds -> onFeeds()
        is SettingsEffect.OpenLink -> context.openLink(effect.url)
        is SettingsEffect.OpenInTab -> context.openInCustomTab(effect.url)
      }
    }
  }
  ResumeEffect(viewModel) { viewModel.postAction(SettingsAction.Resume) }
  SettingsView(state, viewModel::postAction)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsView(state: SettingsState, postAction: (SettingsAction) -> Unit = { }) {
  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.settings)) },
        navigationIcon = { BackButton { postAction(SettingsAction.Back) } }
      )
    }
  ) { padding ->
    // a blank frame, rather than the default settings flashing before the saved ones load
    if (state.loading) return@Scaffold
    Box(
      contentAlignment = Alignment.TopCenter,
      modifier = Modifier.padding(padding).fillMaxWidth().verticalScroll(rememberScrollState())
    ) {
      Column(Modifier.widthIn(max = Dimen.maxContent)) {
        GroupItem(
          title = stringResource(R.string.feeds),
          index = 0,
          count = 1,
          supporting = feedSummary(state),
          leading = { Icon(painterResource(R.drawable.ic_feed), contentDescription = null) },
          trailing = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
          action = Modifier.clickable { postAction(SettingsAction.TapFeeds) }
        )
        ReadingRows(state, postAction)
        UpdateSettingsRows(state, postAction)
        OtherAppRows(state.otherApps, postAction)
        AboutCard(state.versionCode, state.debug, postAction)
      }
    }
  }
}

private fun Context.openLink(url: String) {
  startOtherApp(url) { startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
}

@Composable
private fun feedSummary(state: SettingsState): String {
  if (state.feedCount == 0) return stringResource(R.string.feeds_none)
  val feeds = pluralStringResource(R.plurals.feed_count, state.feedCount, state.feedCount)
  if (state.brokenCount == 0) return feeds
  val broken = pluralStringResource(R.plurals.broken_count, state.brokenCount, state.brokenCount)
  return stringResource(R.string.feeds_with_broken, feeds, broken)
}

@Composable
private fun ReadingRows(state: SettingsState, postAction: (SettingsAction) -> Unit) {
  GroupTitle(stringResource(R.string.reading))
  GroupItem(
    title = stringResource(R.string.mark_read_on_scroll),
    index = 0,
    count = 1,
    supporting = stringResource(R.string.mark_read_on_scroll_summary),
    leading = { Icon(painterResource(R.drawable.ic_done_all), contentDescription = null) },
    trailing = { Switch(checked = state.markReadOnScroll, onCheckedChange = null) },
    action =
      Modifier.toggleable(
        value = state.markReadOnScroll,
        role = Role.Switch,
        onValueChange = { postAction(SettingsAction.SetMarkReadOnScroll(it)) }
      )
  )
}

@Composable
private fun UpdateSettingsRows(state: SettingsState, postAction: (SettingsAction) -> Unit) {
  GroupTitle(stringResource(R.string.background_updates))
  GroupItem(
    title = stringResource(R.string.update_interval),
    index = 0,
    count = 2,
    supporting = state.interval.label(),
    leading = { Icon(painterResource(R.drawable.ic_schedule), contentDescription = null) },
    below = { IntervalButtons(state.interval, onSelect = { postAction(SettingsAction.SetInterval(it)) }) }
  )
  val enabled = state.interval != UpdateInterval.MANUAL
  GroupItem(
    title = stringResource(R.string.wifi_only),
    index = 1,
    count = 2,
    supporting = stringResource(R.string.wifi_only_summary),
    leading = { Icon(painterResource(R.drawable.ic_wifi), contentDescription = null) },
    trailing = { Switch(checked = state.wifiOnly, onCheckedChange = null, enabled = enabled) },
    action =
      Modifier.toggleable(
        value = state.wifiOnly,
        enabled = enabled,
        role = Role.Switch,
        onValueChange = { postAction(SettingsAction.SetWifiOnly(it)) }
      )
  )
}

@Composable
private fun OtherAppRows(otherApps: List<OtherApp>, postAction: (SettingsAction) -> Unit) {
  // the apps last shown, so the card keeps its rows while it fades away
  var shown by remember { mutableStateOf(otherApps) }
  SideEffect { if (otherApps.isNotEmpty()) shown = otherApps }
  // the card fades out before the space closes, or the rows above slide over it while it fades
  AnimatedVisibility(
    visible = otherApps.isNotEmpty(),
    exit = fadeOut(tween(FADE_MILLIS)) + shrinkVertically(tween(FADE_MILLIS, delayMillis = FADE_MILLIS))
  ) {
    Column { OtherAppSection(otherApps.ifEmpty { shown }, postAction) }
  }
}

@Composable
private fun OtherAppSection(otherApps: List<OtherApp>, postAction: (SettingsAction) -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    GroupTitle(stringResource(R.string.more_apps), Modifier.weight(1f))
    IconButton(
      onClick = { postAction(SettingsAction.DismissOtherApps) },
      modifier = Modifier.padding(top = Dimen.medium, end = Dimen.small)
    ) {
      Icon(
        painterResource(R.drawable.ic_close),
        contentDescription = stringResource(R.string.hide_more_apps),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(ButtonDefaults.IconSize)
      )
    }
  }
  GroupCard {
    otherApps.forEach { app ->
      LinkRow(
        title = stringResource(app.title),
        supporting = stringResource(app.summary),
        onClickLabel = stringResource(R.string.open_in_play),
        onClick = { postAction(SettingsAction.TapOtherApp(app)) },
        leading = {
          Image(painterResource(app.icon), contentDescription = null, modifier = Modifier.clip(CircleShape))
        }
      )
    }
  }
}

@Composable
private fun IntervalButtons(selected: UpdateInterval, onSelect: (UpdateInterval) -> Unit) {
  SingleChoiceSegmentedButtonRow(
    Modifier.fillMaxWidth().padding(start = Dimen.medium, end = Dimen.medium, bottom = Dimen.medium)
  ) {
    UpdateInterval.entries.forEachIndexed { index, interval ->
      val description = interval.label()
      SegmentedButton(
        selected = interval == selected,
        onClick = { onSelect(interval) },
        shape = SegmentedButtonDefaults.itemShape(index, UpdateInterval.entries.size),
        contentPadding = PaddingValues(horizontal = Dimen.xsmall),
        // the check mark would leave too little room for the label
        icon = { }
      ) {
        Text(
          text =
            interval.duration?.let { stringResource(R.string.interval_hours_short, it.toHours()) }
              ?: stringResource(R.string.interval_manual_short),
          maxLines = 1,
          autoSize = TextAutoSize.StepBased(minFontSize = MIN_LABEL_SIZE, maxFontSize = LocalTextStyle.current.fontSize),
          modifier = Modifier.clearAndSetSemantics { contentDescription = description }
        )
      }
    }
  }
}

@Composable
private fun UpdateInterval.label(): String =
  duration?.toHours()?.toInt()?.let { pluralStringResource(R.plurals.interval_hours, it, it) } ?: stringResource(R.string.interval_manual)

@PreviewLightDark
@Composable
private fun SettingsPreview() {
  AppTheme {
    SettingsView(
      SettingsState(loading = false, feedCount = 83, brokenCount = 2, otherApps = OtherApp.entries, versionCode = 1, debug = true)
    )
  }
}