package com.banasiak.android.simplenews.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

class SettingsStoreTests {
  @TempDir lateinit var directory: File

  @Test
  fun `starts hourly on any network, and saves changes`() =
    runTest {
      val settings = SettingsStore(PreferenceDataStoreFactory.create(scope = backgroundScope) { File(directory, "s.preferences_pb") })
      settings.updates.first() shouldBeEqualTo UpdateSettings(UpdateInterval.HOUR_1, wifiOnly = false)
      settings.setInterval(UpdateInterval.MANUAL)
      settings.setWifiOnly(true)
      settings.updates.first() shouldBeEqualTo UpdateSettings(UpdateInterval.MANUAL, wifiOnly = true)
      settings.hideRead.first() shouldBeEqualTo false
      settings.setHideRead(true)
      settings.hideRead.first() shouldBeEqualTo true
      settings.markReadOnScroll.first() shouldBeEqualTo false
      settings.setMarkReadOnScroll(true)
      settings.markReadOnScroll.first() shouldBeEqualTo true
      settings.dismissedApps.first() shouldBeEqualTo emptySet()
      settings.dismissApps(setOf("a"))
      settings.dismissApps(setOf("b"))
      settings.dismissedApps.first() shouldBeEqualTo setOf("a", "b")
    }

  @Test
  fun `settings that cannot be read do not replace the schedule`() =
    runTest {
      val store =
        mockk<DataStore<Preferences>> {
          every { data } returns flow { throw IOException() }
          coEvery { updateData(any()) } throws IOException()
        }
      val settings = SettingsStore(store)
      withTimeoutOrNull(60.seconds) { settings.updates.first() } shouldBeEqualTo null
      settings.hideRead.first() shouldBeEqualTo false
      settings.markReadOnScroll.first() shouldBeEqualTo false
      settings.dismissedApps.first() shouldBeEqualTo emptySet()
      settings.dismissApps(setOf("a"))
      settings.setInterval(UpdateInterval.MANUAL)
    }

  @Test
  fun `both settings recover once the file can be read`() =
    runTest {
      var readable = false
      val saved = preferencesOf(booleanPreferencesKey("hide_read") to true, stringPreferencesKey("update_interval") to "MANUAL")
      val settings = SettingsStore(mockk { every { data } returns flow { if (readable) emit(saved) else throw IOException() } })
      val hidden = settings.hideRead.onEach { readable = true }.take(2).toList()
      hidden shouldBeEqualTo listOf(false, true)
      settings.updates.first().interval shouldBeEqualTo UpdateInterval.MANUAL
    }
}