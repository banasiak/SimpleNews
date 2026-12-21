package com.banasiak.android.simplenews.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/**
 * A top app bar that slides away as the list below scrolls down, and comes back on any scroll up.
 * [below] holds controls such as filters that slide away with it. The space behind the status bar
 * keeps its background, so the list never shows under the clock. The screen's Scaffold needs
 * `Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollapsingTopBar(
  title: String,
  scrollBehavior: TopAppBarScrollBehavior,
  navigationIcon: @Composable () -> Unit = { },
  actions: @Composable RowScope.() -> Unit = { },
  below: @Composable ColumnScope.() -> Unit = { }
) {
  val insets = TopAppBarDefaults.windowInsets
  Column(
    Modifier
      .background(MaterialTheme.colorScheme.surface)
      .windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
  ) {
    Layout(
      content = {
        Column {
          TopAppBar(
            title = { Text(title) },
            navigationIcon = navigationIcon,
            actions = actions,
            windowInsets = WindowInsets(0)
          )
          below()
        }
      },
      modifier = Modifier.clipToBounds()
    ) { measurables, constraints ->
      val header = measurables.single().measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
      val state = scrollBehavior.state
      state.heightOffsetLimit = -header.height.toFloat()
      val offset = state.heightOffset.roundToInt()
      layout(header.width, (header.height + offset).coerceAtLeast(0)) { header.place(0, offset) }
    }
  }
}