package com.banasiak.android.simplenews.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.banasiak.android.simplenews.ui.theme.Dimen

@Composable
fun GroupTitle(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
  Text(
    text = text,
    style = MaterialTheme.typography.titleSmall,
    color = color,
    modifier =
      modifier
        .widthIn(max = Dimen.maxContent)
        .fillMaxWidth()
        .padding(start = Dimen.large, end = Dimen.large, top = Dimen.large, bottom = Dimen.small)
        .semantics { heading() }
  )
}

/**
 * A row in a group of [count] that together look like one card. [action] makes it clickable or
 * toggleable, and goes on after the row is clipped, so a press doesn't show outside its corners.
 */
@Composable
fun GroupItem(
  title: String,
  index: Int,
  count: Int,
  action: Modifier,
  modifier: Modifier = Modifier,
  supporting: String? = null,
  titleColor: Color = Color.Unspecified,
  supportingColor: Color = Color.Unspecified,
  leading: @Composable (() -> Unit)? = null,
  trailing: @Composable (() -> Unit)? = null
) {
  val outer = MaterialTheme.shapes.large.topStart
  val inner: CornerSize = MaterialTheme.shapes.extraSmall.topStart
  val top = if (index == 0) outer else inner
  val bottom = if (index == count - 1) outer else inner
  ListItem(
    content = { Text(title, color = titleColor) },
    supportingContent = supporting?.let { { Text(it, color = supportingColor) } },
    leadingContent = leading,
    trailingContent = trailing,
    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    modifier =
      modifier
        .widthIn(max = Dimen.maxContent)
        .padding(start = Dimen.medium, end = Dimen.medium, bottom = if (index == count - 1) Dimen.none else Dimen.groupGap)
        .clip(MaterialTheme.shapes.large.copy(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
        .then(action)
  )
}