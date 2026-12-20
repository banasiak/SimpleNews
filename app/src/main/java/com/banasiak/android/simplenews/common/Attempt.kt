package com.banasiak.android.simplenews.common

import kotlinx.coroutines.CancellationException

/**
 * Returns [block]'s value, or null after passing what it threw to [onFailure]. Rethrows
 * cancellation.
 */
inline fun <T> attempt(onFailure: (Exception) -> Unit = {}, block: () -> T): T? =
  try {
    block()
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    onFailure(e)
    null
  }