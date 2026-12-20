package com.banasiak.android.simplenews

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.banasiak.android.simplenews.main.MainScreen
import com.banasiak.android.simplenews.settings.SettingsScreen
import com.banasiak.android.simplenews.ui.theme.AppTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.serialization.Serializable

@Serializable
data object MainRoute : NavKey

@Serializable
data object SettingsRoute : NavKey

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    setContent {
      AppTheme { SimpleNewsApp() }
    }
  }
}

@Composable
private fun SimpleNewsApp() {
  val backStack = rememberNavBackStack(MainRoute)

  // a second tap during the transition must not pop Main too, or add Settings twice
  fun back() {
    if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
  }

  fun toSettings() {
    if (backStack.lastOrNull() != SettingsRoute) backStack.add(SettingsRoute)
  }
  NavDisplay(
    backStack = backStack,
    onBack = ::back,
    // in this order, so that each entry's ViewModel gets a SavedStateHandle of its own
    entryDecorators =
      listOf(
        rememberSaveableStateHolderNavEntryDecorator(),
        rememberViewModelStoreNavEntryDecorator()
      ),
    entryProvider =
      entryProvider {
        entry<MainRoute> { MainScreen(hiltViewModel(), onSettings = ::toSettings) }
        entry<SettingsRoute> { SettingsScreen(hiltViewModel(), onBack = ::back) }
      }
  )
}