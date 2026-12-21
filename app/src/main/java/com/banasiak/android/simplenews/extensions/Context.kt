package com.banasiak.android.simplenews.extensions

import android.content.ActivityNotFoundException
import android.content.Context
import timber.log.Timber

/**
 * Runs [start], which opens another app, and returns false if no app can handle it. [missing]
 * names what was missing, for the log.
 */
inline fun Context.startOtherApp(missing: String, start: Context.() -> Unit): Boolean =
  try {
    start()
    true
  } catch (e: ActivityNotFoundException) {
    Timber.w(e, "No app for $missing")
    false
  }