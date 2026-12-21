package com.banasiak.android.simplenews.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.banasiak.android.simplenews.R

/** Stands in for a list when the user follows no feeds, on the main screen and the Feeds screen alike. */
@Composable
fun NoFeeds(onAdd: () -> Unit, onImport: () -> Unit) {
  Centered(Modifier.verticalScroll(rememberScrollState())) {
    Message(stringResource(R.string.no_feeds))
    Button(onClick = onAdd) { Text(stringResource(R.string.add_feed)) }
    OutlinedButton(onClick = onImport) { Text(stringResource(R.string.import_opml)) }
  }
}