package com.banasiak.android.simplenews.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.banasiak.android.simplenews.R
import com.banasiak.android.simplenews.data.UpdateInterval
import com.banasiak.android.simplenews.ui.GroupItem
import com.banasiak.android.simplenews.ui.GroupTitle
import com.banasiak.android.simplenews.ui.theme.AppTheme
import com.banasiak.android.simplenews.ui.theme.Dimen

@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onBack: () -> Unit, onFeeds: () -> Unit) {
  val state by viewModel.stateFlow.collectAsStateWithLifecycle()

  LaunchedEffect(viewModel) {
    viewModel.effectFlow.collect { effect ->
      when (effect) {
        SettingsEffect.NavBack -> onBack()
        SettingsEffect.ToFeeds -> onFeeds()
      }
    }
  }
  SettingsView(state, viewModel::postAction)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsView(state: SettingsState, postAction: (SettingsAction) -> Unit = { }) {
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
        UpdateSettingsRows(state, onInterval = { choosingInterval = true }, postAction = postAction)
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
private fun UpdateSettingsRows(state: SettingsState, onInterval: () -> Unit, postAction: (SettingsAction) -> Unit) {
  GroupTitle(stringResource(R.string.background_updates))
  GroupItem(
    title = stringResource(R.string.update_interval),
    index = 0,
    count = 2,
    supporting = stringResource(state.interval.label()),
    leading = { Icon(painterResource(R.drawable.ic_schedule), contentDescription = null) },
    action = Modifier.clickable(onClick = onInterval)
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

@PreviewLightDark
@Composable
private fun SettingsPreview() {
  AppTheme { SettingsView(SettingsState(loading = false, feedCount = 83, brokenCount = 2)) }
}