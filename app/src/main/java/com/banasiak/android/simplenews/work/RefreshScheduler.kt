package com.banasiak.android.simplenews.work

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import com.banasiak.android.simplenews.data.SettingsStore
import com.banasiak.android.simplenews.data.UpdateSettings
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/** Keeps WorkManager's schedule for background updates the same as the settings. */
@Singleton
class RefreshScheduler @Inject constructor(
  private val settings: SettingsStore,
  // WorkManager asks App for its configuration, so it can't be created while App is being injected
  private val workManager: Provider<WorkManager>
) {
  /** Applies the settings now and after every change. Runs until it's canceled. */
  suspend fun followSettings() = settings.updates.collect { apply(it) }

  private fun apply(updates: UpdateSettings) {
    Timber.d("Scheduling updates: $updates")
    val interval = updates.interval.duration
    if (interval == null) {
      workManager.get().cancelUniqueWork(WORK_NAME)
      return
    }
    val network = if (updates.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
    val request =
      PeriodicWorkRequest
        .Builder(RefreshWorker::class.java, interval)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
        .build()
    // UPDATE keeps the time of the last run, so opening the app doesn't restart the wait
    // set even when nothing changed: an update started after the app was swiped away can freeze without it
    workManager.get().enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
  }

  private companion object {
    const val WORK_NAME = "refresh"
  }
}