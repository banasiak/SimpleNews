package com.banasiak.android.simplenews.ui

import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.banasiak.android.simplenews.R

/** A row in a card of links that leave the app, the way CoinFlip2's About screen lists them. */
@Composable
fun LinkRow(
  title: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  supporting: String? = null,
  onClickLabel: String? = null,
  leading: @Composable () -> Unit
) {
  ListItem(
    content = { Text(title) },
    modifier = modifier.clickable(onClickLabel = onClickLabel, onClick = onClick),
    supportingContent = supporting?.let { { Text(it) } },
    leadingContent = leading,
    trailingContent = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
    verticalAlignment = Alignment.CenterVertically,
    colors =
      ListItemDefaults.colors(
        containerColor = Color.Transparent,
        leadingIconColor = MaterialTheme.colorScheme.primary
      )
  )
}