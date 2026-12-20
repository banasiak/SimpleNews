package com.banasiak.android.simplenews.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith

private const val DURATION_MILLIS = 300
private const val RECEDED_SCALE = 0.75f

private fun <T> spec(): FiniteAnimationSpec<T> = tween(DURATION_MILLIS, easing = EaseInOutSine)

/** Slides the new screen in from the end edge, over the old one, which shrinks and fades. */
fun AnimatedContentTransitionScope<*>.openScreen(): ContentTransform =
  slideIntoContainer(SlideDirection.Start, spec()) togetherWith
    scaleOut(spec(), targetScale = RECEDED_SCALE) + fadeOut(spec())

/**
 * The reverse of [openScreen]. Use it for both the back button and the back gesture, because
 * NavDisplay can switch from one to the other when the finger lifts.
 */
fun AnimatedContentTransitionScope<*>.closeScreen(): ContentTransform =
  scaleIn(spec(), initialScale = RECEDED_SCALE) + fadeIn(spec()) togetherWith
    slideOutOfContainer(SlideDirection.End, spec())