package com.banasiak.android.simplenews.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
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
      settings.setInterval(UpdateInterval.MANUAL)
    }
}