package com.banasiak.android.simplenews.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

data class UpdateSettings(val interval: UpdateInterval = UpdateInterval.HOUR_1, val wifiOnly: Boolean = false)

/** The background update choices, kept in DataStore. */
@Singleton
class SettingsStore @Inject constructor(private val store: DataStore<Preferences>) {
  val updates: Flow<UpdateSettings> =
    store.data
      // the defaults would replace a schedule that the user chose
      .retryWhen { e, _ ->
        if (e !is IOException) return@retryWhen false
        Timber.e(e, "Unable to read settings")
        delay(RETRY)
        true
      }.map { prefs ->
        val defaults = UpdateSettings()
        UpdateSettings(
          interval = UpdateInterval.entries.find { it.name == prefs[INTERVAL] } ?: defaults.interval,
          wifiOnly = prefs[WIFI_ONLY] ?: defaults.wifiOnly
        )
      }.distinctUntilChanged()

  suspend fun setInterval(interval: UpdateInterval) {
    save { it[INTERVAL] = interval.name }
  }

  suspend fun setWifiOnly(wifiOnly: Boolean) {
    save { it[WIFI_ONLY] = wifiOnly }
  }

  private suspend fun save(change: (MutablePreferences) -> Unit) {
    try {
      store.edit { change(it) }
    } catch (e: IOException) {
      Timber.e(e, "Unable to save settings")
    }
  }

  private companion object {
    val RETRY = 5.seconds
    val INTERVAL = stringPreferencesKey("update_interval")
    val WIFI_ONLY = booleanPreferencesKey("wifi_only")
  }
}