package com.banasiak.android.simplenews.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.getValue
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
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.banasiak.android.simplenews.R
import com.banasiak.android.simplenews.data.UpdateInterval
import com.banasiak.android.simplenews.ui.GroupItem
import com.banasiak.android.simplenews.ui.GroupTitle
import com.banasiak.android.simplenews.ui.LinkRow
import com.banasiak.android.simplenews.ui.theme.AppTheme
import com.banasiak.android.simplenews.ui.theme.Dimen
import timber.log.Timber

private val MIN_LABEL_SIZE = 8.sp

@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onBack: () -> Unit, onFeeds: () -> Unit) {
  val state by viewModel.stateFlow.collectAsStateWithLifecycle()
  val context = LocalContext.current

  LaunchedEffect(viewModel) {
    viewModel.effectFlow.collect { effect ->
      when (effect) {
        SettingsEffect.NavBack -> onBack()
        SettingsEffect.ToFeeds -> onFeeds()
        is SettingsEffect.OpenStore -> context.openStore(effect.url)
      }
    }
  }
  LifecycleResumeEffect(viewModel) {
    viewModel.postAction(SettingsAction.Resume)
    onPauseOrDispose { }
  }
  SettingsView(state, viewModel::postAction)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsView(state: SettingsState, postAction: (SettingsAction) -> Unit = { }) {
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
    }
  ) { padding ->
    // a blank frame, rather than the default settings flashing before the saved ones load
    if (state.loading) return@Scaffold
    Box(
      contentAlignment = Alignment.TopCenter,
      modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(padding)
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
        UpdateSettingsRows(state, postAction)
        OtherAppRows(state.otherApps, postAction)
      }
    }
  }
}

private fun Context.openStore(url: String) {
  try {
    startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
  } catch (e: ActivityNotFoundException) {
    Timber.w(e, "No app for the store listing")
  }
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
private fun UpdateSettingsRows(state: SettingsState, postAction: (SettingsAction) -> Unit) {
  GroupTitle(stringResource(R.string.background_updates))
  GroupItem(
    title = stringResource(R.string.update_interval),
    index = 0,
    count = 2,
    supporting = stringResource(state.interval.label()),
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
  if (otherApps.isEmpty()) return
  GroupTitle(stringResource(R.string.more_apps))
  Card(
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    modifier = Modifier.widthIn(max = Dimen.maxContent).fillMaxWidth().padding(horizontal = Dimen.medium)
  ) {
    otherApps.forEach { app ->
      LinkRow(
        title = stringResource(app.title()),
        supporting = stringResource(app.summary()),
        onClickLabel = stringResource(R.string.open_in_play),
        onClick = { postAction(SettingsAction.TapOtherApp(app)) },
        leading = {
          Image(painterResource(app.icon()), contentDescription = null, modifier = Modifier.clip(CircleShape))
        }
      )
    }
  }
}

@StringRes
private fun OtherApp.title(): Int =
  when (this) {
    OtherApp.URL_SANITIZER -> R.string.url_sanitizer
    OtherApp.COIN_FLIP -> R.string.coin_flip
  }

@StringRes
private fun OtherApp.summary(): Int =
  when (this) {
    OtherApp.URL_SANITIZER -> R.string.url_sanitizer_summary
    OtherApp.COIN_FLIP -> R.string.coin_flip_summary
  }

@DrawableRes
private fun OtherApp.icon(): Int =
  when (this) {
    OtherApp.URL_SANITIZER -> R.drawable.ic_url_sanitizer
    OtherApp.COIN_FLIP -> R.drawable.ic_coin_flip
  }

@Composable
private fun IntervalButtons(selected: UpdateInterval, onSelect: (UpdateInterval) -> Unit) {
  SingleChoiceSegmentedButtonRow(
    Modifier.fillMaxWidth().padding(start = Dimen.medium, end = Dimen.medium, bottom = Dimen.medium)
  ) {
    UpdateInterval.entries.forEachIndexed { index, interval ->
      val description = stringResource(interval.label())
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

@StringRes
private fun UpdateInterval.label(): Int =
  when (this) {
    UpdateInterval.MANUAL -> R.string.interval_manual
    UpdateInterval.HOUR_1 -> R.string.interval_1_hour
    UpdateInterval.HOURS_4 -> R.string.interval_4_hours
    UpdateInterval.HOURS_12 -> R.string.interval_12_hours
    UpdateInterval.HOURS_24 -> R.string.interval_24_hours
  }

@PreviewLightDark
@Composable
private fun SettingsPreview() {
  AppTheme {
    SettingsView(SettingsState(loading = false, feedCount = 83, brokenCount = 2, otherApps = OtherApp.entries))
  }
}