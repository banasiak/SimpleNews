package com.banasiak.android.simplenews.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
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

/** The user's choices, kept in DataStore. */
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

  /** True if the article list leaves out articles that were read. */
  val hideRead: Flow<Boolean> = flag(HIDE_READ)

  /** True if an article is marked as read when it scrolls off the top of the list. */
  val markReadOnScroll: Flow<Boolean> = flag(MARK_READ_ON_SCROLL)

  /** The package names of the owner's other apps that the user hid from settings. */
  val dismissedApps: Flow<Set<String>> = read(DISMISSED_APPS, emptySet())

  suspend fun setInterval(interval: UpdateInterval) {
    save { it[INTERVAL] = interval.name }
  }

  suspend fun setWifiOnly(wifiOnly: Boolean) {
    save { it[WIFI_ONLY] = wifiOnly }
  }

  suspend fun setHideRead(hideRead: Boolean) {
    save { it[HIDE_READ] = hideRead }
  }

  suspend fun setMarkReadOnScroll(markReadOnScroll: Boolean) {
    save { it[MARK_READ_ON_SCROLL] = markReadOnScroll }
  }

  /** Adds [packageNames] to [dismissedApps]. */
  suspend fun dismissApps(packageNames: Set<String>) {
    save { it[DISMISSED_APPS] = it[DISMISSED_APPS].orEmpty() + packageNames }
  }

  // off until it can be read, because the list can't wait for the setting
  private fun flag(key: Preferences.Key<Boolean>): Flow<Boolean> = read(key, false)

  private fun <T> read(key: Preferences.Key<T>, default: T): Flow<T> =
    store.data
      .retryWhen { e, _ ->
        if (e !is IOException) return@retryWhen false
        emit(emptyPreferences())
        delay(RETRY)
        true
      }.map { it[key] ?: default }
      .distinctUntilChanged()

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
    val HIDE_READ = booleanPreferencesKey("hide_read")
    val MARK_READ_ON_SCROLL = booleanPreferencesKey("mark_read_on_scroll")
    val DISMISSED_APPS = stringSetPreferencesKey("dismissed_apps")
  }
}