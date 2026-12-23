package com.banasiak.android.simplenews.feeds

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.banasiak.android.simplenews.R
import com.banasiak.android.simplenews.common.attempt
import com.banasiak.android.simplenews.common.sharedAddress
import com.banasiak.android.simplenews.ui.theme.AppTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Shows the "Add a feed" sheet over an app that shared a link, or asks whether to import the feeds
 * in an OPML file that another app opened or shared.
 */
@AndroidEntryPoint
class AddFeedActivity : ComponentActivity() {
  private val viewModel: FeedsViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    // any app can send this with any extras. One of a class this app doesn't have throws when it's
    // read, and the ViewModel's saved state starts from them, so only the text is kept
    val file = attempt { intent.file() }
    val shared = attempt { intent.takeIf { it.action == Intent.ACTION_SEND }?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() }
    intent.replaceExtras(null as Bundle?)
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    if (file != null) {
      setContent { AppTheme { ImportFileScreen(viewModel, file.toString(), onClose = ::finish, onDone = ::close) } }
      return
    }
    // the form outlives a rotation, but not the process
    if (viewModel.stateFlow.value.addressForm == null) {
      // any app can send this, so it may be looked up, but nothing is saved until the user taps Add
      val address = sharedAddress(shared)
      if (address == null) {
        close(getString(R.string.nothing_shared))
        return
      }
      viewModel.postAction(FeedsAction.ShareAddress(address))
    }
    setContent {
      AppTheme { AddFeedScreen(viewModel, onClose = ::finish, onAdded = { close(getString(R.string.added, it)) }) }
    }
  }

  private fun close(message: String) {
    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    finish()
  }
}

@Composable
private fun AddFeedScreen(viewModel: FeedsViewModel, onClose: () -> Unit, onAdded: (String) -> Unit) {
  val state by viewModel.stateFlow.collectAsStateWithLifecycle()
  val form = state.addressForm

  LaunchedEffect(viewModel) {
    viewModel.effectFlow.collect { if (it is FeedsEffect.ShowAdded) onAdded(it.title) }
  }
  LaunchedEffect(form == null) { if (form == null) onClose() }
  if (form != null) AddSheet(form, state.folders, viewModel::postAction)
}

// only a content address, which comes with permission to read it. A file address could name this
// app's own private files
private fun Intent.file(): Uri? =
  when (action) {
    Intent.ACTION_VIEW -> data
    // a shared link can come with a picture attached, which isn't a file to import
    Intent.ACTION_SEND -> if (type == "text/plain") null else IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java)
    else -> null
  }?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }

@Composable
private fun ImportFileScreen(viewModel: FeedsViewModel, file: String, onClose: () -> Unit, onDone: (String) -> Unit) {
  val state by viewModel.stateFlow.collectAsStateWithLifecycle()
  val resources = LocalResources.current

  LaunchedEffect(viewModel) {
    viewModel.postAction(FeedsAction.OpenFile(file))
    viewModel.effectFlow.collect { effect -> resources.importMessage(effect)?.let(onDone) }
  }
  state.fileImport?.let { ImportDialog(it, viewModel::postAction, onCancel = onClose) }
}