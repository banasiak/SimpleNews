package com.banasiak.android.simplenews.main

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.amshove.kluent.shouldBeEqualTo
import org.amshove.kluent.shouldBeInRange
import org.junit.jupiter.api.Test

class SwipeToReadTests {
  private fun swipe(drag: Float, velocity: Float = 0f) = isSwipe(drag, velocity, threshold = 100f, fling = 1000f)

  @Test
  fun `a long drag counts either way, and a short one doesn't`() {
    swipe(100f) shouldBeEqualTo true
    swipe(-100f) shouldBeEqualTo true
    swipe(99f) shouldBeEqualTo false
  }

  @Test
  fun `a short drag counts when flung onward, but not when flung back`() {
    swipe(30f, 1000f) shouldBeEqualTo true
    swipe(-30f, -1000f) shouldBeEqualTo true
    swipe(30f, -1000f) shouldBeEqualTo false
    swipe(0f, 1000f) shouldBeEqualTo false
  }

  @Test
  fun `the card follows a small drag and never passes the limit`() {
    resisted(10f, 150f).shouldBeInRange(9.9f, 10f)
    resisted(-5000f, 150f) shouldBeEqualTo -150f
  }

  // a frame every 16 ms of the test's clock
  private object Frames : MonotonicFrameClock {
    private var now = 0L

    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
      delay(16)
      now += 16_000_000
      return onFrame(now)
    }
  }

  @Test
  fun `a released card returns to the middle`() =
    runTest(Frames) {
      val swipe = SwipeOffset(150f)
      swipe.dragBy(1000f)
      swipe.offset.shouldBeInRange(149f, 150f)
      val returns = mutableListOf<Float>()
      swipe.settle { returns += swipe.offset }
      swipe.offset shouldBeEqualTo 0f
      swipe.drag shouldBeEqualTo 0f
      // once, as it passes the middle rather than at rest
      returns.single().shouldBeInRange(-30f, -0.1f)
    }

  @Test
  fun `a card caught as it returns follows the finger, then returns again`() =
    runTest(Frames) {
      val swipe = SwipeOffset(150f)
      swipe.dragBy(100f)
      var returns = 0
      val first = launch { swipe.settle { returns++ } }
      delay(50)
      val caught = swipe.offset
      swipe.dragBy(1f)
      swipe.offset.shouldBeInRange(caught, caught + 1f)
      val held = swipe.offset
      first.join()
      swipe.offset shouldBeEqualTo held
      returns shouldBeEqualTo 1
      swipe.settle { returns++ }
      swipe.offset shouldBeEqualTo 0f
      returns shouldBeEqualTo 2
    }
}