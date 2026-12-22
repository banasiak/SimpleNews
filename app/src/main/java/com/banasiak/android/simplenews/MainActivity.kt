package com.banasiak.android.simplenews

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.banasiak.android.simplenews.feeds.FeedsScreen
import com.banasiak.android.simplenews.feeds.FeedsStart
import com.banasiak.android.simplenews.main.MainScreen
import com.banasiak.android.simplenews.settings.SettingsScreen
import com.banasiak.android.simplenews.ui.closeScreen
import com.banasiak.android.simplenews.ui.openScreen
import com.banasiak.android.simplenews.ui.theme.AppTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.serialization.Serializable

@Serializable
data object MainRoute : NavKey

@Serializable
data object SettingsRoute : NavKey

@Serializable
data class FeedsRoute(val start: FeedsStart? = null) : NavKey

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    // any app can start this with any extras, and a ViewModel's saved state starts from them. The
    // app itself sends none
    intent.replaceExtras(null as Bundle?)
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

  // a second tap during the transition must not add a screen twice, and Main always stays
  fun back() {
    if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
  }

  // a second tap must not close the screen underneath too
  fun close(route: NavKey) {
    if (backStack.lastOrNull() == route) back()
  }

  fun open(route: NavKey) {
    // by screen, since a route can carry arguments: tapping Add and then Import must not stack two Feeds screens
    if (backStack.lastOrNull()?.let { it::class } != route::class) backStack.add(route)
  }
  NavDisplay(
    backStack = backStack,
    onBack = ::back,
    // shows around a screen that has shrunk
    modifier = Modifier.background(MaterialTheme.colorScheme.background),
    // in this order, so that each entry's ViewModel gets a SavedStateHandle of its own
    entryDecorators =
      listOf(
        rememberSaveableStateHolderNavEntryDecorator(),
        rememberViewModelStoreNavEntryDecorator()
      ),
    transitionSpec = { openScreen() },
    popTransitionSpec = { closeScreen() },
    predictivePopTransitionSpec = { closeScreen() },
    entryProvider =
      entryProvider {
        entry<MainRoute> { MainScreen(hiltViewModel(), onSettings = { open(SettingsRoute) }, onFeeds = { open(FeedsRoute(it)) }) }
        entry<SettingsRoute> { SettingsScreen(hiltViewModel(), onBack = { close(SettingsRoute) }, onFeeds = { open(FeedsRoute()) }) }
        entry<FeedsRoute> { route -> FeedsScreen(hiltViewModel(), route.start, onBack = { close(route) }) }
      }
  )
}