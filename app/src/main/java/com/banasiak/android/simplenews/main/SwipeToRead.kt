package com.banasiak.android.simplenews.main

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import com.banasiak.android.simplenews.R
import com.banasiak.android.simplenews.ui.theme.Dimen
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atanh
import kotlin.math.sign
import kotlin.math.tanh

// short of 1, where atanh is infinite
private const val MAX_STRETCH = 0.99f

/**
 * Lets [content] be swiped either way. It always springs back, and [onSwipe] runs as it first
 * reaches the middle, if the swipe went far or fast enough. The icon behind it shows what that does to an article that is
 * [read] or not.
 */
@Composable
fun SwipeToRead(read: Boolean, onSwipe: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  val scope = rememberCoroutineScope()
  val haptics = LocalHapticFeedback.current
  val currentOnSwipe by rememberUpdatedState(onSwipe)
  val (limit, threshold, fling) =
    with(LocalDensity.current) {
      Triple(Dimen.swipeLimit.toPx(), Dimen.swipe.toPx(), Dimen.swipeFling.toPx())
    }
  val swipe = remember(limit) { SwipeOffset(limit) }
  val moved by remember(swipe) { derivedStateOf { swipe.offset != 0f } }
  // the side being swiped toward, which the bounce past the middle doesn't change
  var side by remember { mutableFloatStateOf(0f) }

  val draggable =
    rememberDraggableState { delta ->
      val before = abs(swipe.drag)
      swipe.dragBy(delta)
      side = sign(swipe.drag)
      if (before < threshold && abs(swipe.drag) >= threshold) {
        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
      }
    }
  Box(
    modifier.draggable(
      state = draggable,
      orientation = Orientation.Horizontal,
      onDragStopped = { velocity ->
        val swiped = isSwipe(swipe.drag, velocity, threshold, fling)
        scope.launch { swipe.settle(onReturn = { if (swiped) currentOnSwipe() }) }
      }
    )
  ) {
    if (moved) {
      Box(
        contentAlignment = if (side > 0) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight,
        modifier = Modifier.matchParentSize().background(MaterialTheme.colorScheme.secondaryContainer, CardDefaults.shape)
      ) {
        Icon(
          painter = painterResource(if (read) R.drawable.ic_unread else R.drawable.ic_check),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSecondaryContainer,
          modifier =
            Modifier
              .padding(horizontal = Dimen.large)
              .graphicsLayer { alpha = (swipe.offset * side / threshold).coerceIn(0f, 1f) }
        )
      }
    }
    Box(Modifier.graphicsLayer { translationX = swipe.offset }) { content() }
  }
}

/** Where a swiped card is: [drag] is how far the finger went, and [offset] how far the card did. */
internal class SwipeOffset(private val limit: Float) {
  var offset by mutableFloatStateOf(0f)
    private set
  var drag = 0f
    private set
  private var settling: Job? = null

  /**
   * Follows the finger, and stops a [settle] that's still running. It must not suspend: a movement
   * that was queued could arrive after the release, cancel the settling and leave the card stranded.
   */
  fun dragBy(delta: Float) {
    settling?.let {
      it.cancel()
      settling = null
      drag = unresisted(offset, limit)
    }
    drag += delta
    offset = resisted(drag, limit)
  }

  /**
   * Springs back to the middle and past it, then comes to rest. [onReturn] runs exactly once: when
   * the card first reaches the middle, or when something stops it before that.
   */
  suspend fun settle(onReturn: () -> Unit) =
    coroutineScope {
      settling?.cancel()
      settling =
        launch {
          val start = offset
          var returned = false
          try {
            animate(start, 0f, animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) { value, _ ->
              offset = value
              if (!returned && value * start <= 0) {
                returned = true
                onReturn()
              }
            }
          } finally {
            if (!returned) onReturn()
          }
          settling = null
          drag = 0f
        }
    }
}

/** Returns how far to move the card for a [drag]: nearly all of it at first, and never past [limit]. */
internal fun resisted(drag: Float, limit: Float): Float = limit * tanh(drag / limit)

/** Returns the drag that [resisted] turns into [offset]. */
internal fun unresisted(offset: Float, limit: Float): Float = limit * atanh((offset / limit).coerceIn(-MAX_STRETCH, MAX_STRETCH))

/** Returns true if a drag released at [velocity] went past [threshold], or was flung onward at [fling] or faster. */
internal fun isSwipe(drag: Float, velocity: Float, threshold: Float, fling: Float): Boolean =
  abs(drag) >= threshold || (abs(velocity) >= fling && sign(velocity) == sign(drag))