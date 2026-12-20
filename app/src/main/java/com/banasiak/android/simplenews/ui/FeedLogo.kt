package com.banasiak.android.simplenews.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import com.banasiak.android.simplenews.ui.theme.Dimen
import java.text.BreakIterator

private const val CORNER_PERCENT = 25

/** Returns the first character as a reader sees it: an emoji can take several in a string. */
internal fun firstCharacter(text: String): String =
  BreakIterator.getCharacterInstance().run {
    setText(text)
    text.take(next().coerceAtLeast(0))
  }

/** The logo at [url], or the first letter of [feedName] until it loads. Screen readers skip it. */
@Composable
fun FeedLogo(feedName: String, url: String?, size: Dp = Dimen.logo) {
  var loaded by remember(url) { mutableStateOf(false) }
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier
        .size(size)
        .clip(RoundedCornerShape(CORNER_PERCENT))
        // white, because many logos are dark on a transparent background
        .background(if (loaded) Color.White else MaterialTheme.colorScheme.secondaryContainer)
        .clearAndSetSemantics { }
  ) {
    if (!loaded) {
      Text(
        text = remember(feedName) { firstCharacter(feedName) }.uppercase(),
        style =
          when {
            size >= Dimen.logoLarge -> MaterialTheme.typography.titleLarge
            size >= Dimen.logoMedium -> MaterialTheme.typography.labelLarge
            else -> MaterialTheme.typography.labelSmall
          },
        color = MaterialTheme.colorScheme.onSecondaryContainer
      )
    }
    if (url != null) {
      AsyncImage(model = url, contentDescription = null, onSuccess = { loaded = true }, modifier = Modifier.fillMaxSize())
    }
  }
}