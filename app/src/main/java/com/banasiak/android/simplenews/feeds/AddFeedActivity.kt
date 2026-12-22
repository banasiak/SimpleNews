package com.banasiak.android.simplenews.feeds

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.banasiak.android.simplenews.R
import com.banasiak.android.simplenews.common.attempt
import com.banasiak.android.simplenews.common.sharedAddress
import com.banasiak.android.simplenews.ui.theme.AppTheme
import dagger.hilt.android.AndroidEntryPoint

/** Shows the "Add a feed" sheet over an app that shared a link. */
@AndroidEntryPoint
class AddFeedActivity : ComponentActivity() {
  private val viewModel: FeedsViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    // any app can send this with any extras. One of a class this app doesn't have throws when it's
    // read, and the ViewModel's saved state starts from them, so only the text is kept
    val shared = attempt { intent.takeIf { it.action == Intent.ACTION_SEND }?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() }
    intent.replaceExtras(null as Bundle?)
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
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