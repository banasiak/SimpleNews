package com.banasiak.android.simplenews.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.banasiak.android.simplenews.R
import com.banasiak.android.simplenews.ui.theme.Dimen

/** Fills the space it's given and centers [content] in it, one item above another. */
@Composable
fun Centered(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(Dimen.medium, Alignment.CenterVertically),
    modifier = Modifier.fillMaxSize().then(modifier).padding(Dimen.large),
    content = content
  )
}

/** A short message that stands in for an empty screen or list. */
@Composable
fun Message(text: String) {
  Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
}

@Composable
fun BackButton(onClick: () -> Unit) {
  IconButton(onClick = onClick) {
    Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
  }
}

/** Runs [onResume] each time the screen comes back to the foreground, and when it first shows. */
@Composable
fun ResumeEffect(key: Any?, onResume: () -> Unit) {
  LifecycleResumeEffect(key) {
    onResume()
    onPauseOrDispose { }
  }
}

/**
 * Shows [message] with an Undo button, in place of any snackbar already showing, since only the
 * latest change can be undone. Returns true if the user tapped Undo.
 */
suspend fun SnackbarHostState.showUndo(message: String, undo: String): Boolean {
  currentSnackbarData?.dismiss()
  return showSnackbar(message = message, actionLabel = undo, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed
}