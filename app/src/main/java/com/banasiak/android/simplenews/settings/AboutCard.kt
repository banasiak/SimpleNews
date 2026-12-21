package com.banasiak.android.simplenews.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.banasiak.android.simplenews.R
import com.banasiak.android.simplenews.ui.GroupCard
import com.banasiak.android.simplenews.ui.GroupTitle
import com.banasiak.android.simplenews.ui.LinkRow
import com.banasiak.android.simplenews.ui.theme.Dimen

// the same size as the other apps' icons
private val APP_ICON_SIZE = 32.dp

@Composable
fun AboutCard(versionCode: Int, debug: Boolean, postAction: (SettingsAction) -> Unit) {
  GroupTitle(stringResource(R.string.about))
  GroupCard {
    ListItem(
      content = { Text(stringResource(R.string.app_name)) },
      supportingContent = { Text(stringResource(R.string.version, versionCode)) },
      leadingContent = { AppIcon(debug, Modifier.size(APP_ICON_SIZE)) },
      trailingContent = { BuildLabel(debug) },
      modifier = Modifier.clickable(onClickLabel = stringResource(R.string.open_in_play)) { postAction(SettingsAction.TapApp) },
      verticalAlignment = Alignment.CenterVertically,
      colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
    LinkRow(
      title = stringResource(R.string.source_code),
      onClick = { postAction(SettingsAction.TapSourceCode) },
      leading = { Icon(painterResource(R.drawable.ic_code), contentDescription = null) }
    )
  }
  Text(
    text = stringResource(R.string.copyright) + "\n" + stringResource(R.string.created_with),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
    // a hidden link, like the one in CoinFlip2's About screen, so it shows no ripple
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(interactionSource = null, indication = null) { postAction(SettingsAction.TapFootnote) }
        .padding(Dimen.large)
  )
}

// the launcher icon is adaptive, which painterResource can't draw, so it's rebuilt from its layers.
// A launcher's mask shows only the middle 72dp of the 108dp foreground, hence the 1.5 scale
@Composable
private fun AppIcon(debug: Boolean, modifier: Modifier = Modifier) {
  Box(modifier.clip(CircleShape).background(colorResource(R.color.ic_launcher_background))) {
    val layer = Modifier.matchParentSize().graphicsLayer(scaleX = 1.5f, scaleY = 1.5f)
    Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = layer)
    if (debug) {
      Image(painterResource(R.drawable.ic_launcher_debug_badge), contentDescription = null, modifier = layer)
    }
  }
}

// a label, not a button, so it isn't one of Material's chips, which all take a click
@Composable
private fun BuildLabel(debug: Boolean) {
  val colors = MaterialTheme.colorScheme
  Surface(
    shape = MaterialTheme.shapes.small,
    color = if (debug) colors.errorContainer else colors.secondaryContainer,
    contentColor = if (debug) colors.onErrorContainer else colors.onSecondaryContainer
  ) {
    Text(
      stringResource(if (debug) R.string.build_debug else R.string.build_release),
      style = MaterialTheme.typography.labelMedium,
      modifier = Modifier.padding(horizontal = Dimen.small, vertical = 2.dp)
    )
  }
}