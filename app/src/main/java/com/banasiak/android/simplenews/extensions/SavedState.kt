package com.banasiak.android.simplenews.extensions

import android.os.Parcelable
import androidx.lifecycle.SavedStateHandle
import timber.log.Timber

fun <T> SavedStateHandle.save(state: T) {
  Timber.d("Persisting state to SavedStateHandle: $state")
  if (state !is Parcelable) {
    throw IllegalArgumentException("Unable to save state because it is not Parcelable")
  }
  this.set("state", state)
}

/** Returns the saved state, or null if there's none or it isn't a [T]. */
inline fun <reified T> SavedStateHandle.restore(): T? {
  val state = this.get<Any?>("state") as? T
  Timber.d("Loaded state from SavedStateHandle: $state")
  return state
}