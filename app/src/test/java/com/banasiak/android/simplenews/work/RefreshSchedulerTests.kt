package com.banasiak.android.simplenews.work

import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import com.banasiak.android.simplenews.data.SettingsStore
import com.banasiak.android.simplenews.data.UpdateInterval
import com.banasiak.android.simplenews.data.UpdateSettings
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.test.runTest
import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test
import java.time.Duration

class RefreshSchedulerTests {
  private val updates = MutableStateFlow(UpdateSettings())
  private val requests = mutableListOf<PeriodicWorkRequest>()
  private val policies = mutableListOf<ExistingPeriodicWorkPolicy>()
  private val workManager =
    mockk<WorkManager>(relaxed = true) {
      every { enqueueUniquePeriodicWork("refresh", capture(policies), capture(requests)) } returns mockk()
    }

  private val scheduler =
    RefreshScheduler(
      mockk<SettingsStore> { every { updates } returns this@RefreshSchedulerTests.updates.take(1) }
    ) { workManager }

  @Test
  fun `follows the interval and the network setting`() =
    runTest {
      updates.value = UpdateSettings(UpdateInterval.HOURS_4, wifiOnly = true)
      scheduler.followSettings()
      policies shouldBeEqualTo listOf(ExistingPeriodicWorkPolicy.UPDATE)
      requests.single().workSpec.run {
        intervalDuration shouldBeEqualTo Duration.ofHours(4).toMillis()
        constraints.requiredNetworkType shouldBeEqualTo NetworkType.UNMETERED
      }
    }

  @Test
  fun `updating by hand cancels the schedule`() =
    runTest {
      updates.value = UpdateSettings(UpdateInterval.MANUAL)
      scheduler.followSettings()
      verify { workManager.cancelUniqueWork("refresh") }
      requests shouldBeEqualTo emptyList()
    }

  @Test
  fun `sets the schedule at every start, even when nothing changed`() =
    runTest {
      repeat(2) { scheduler.followSettings() }
      policies shouldBeEqualTo List(2) { ExistingPeriodicWorkPolicy.UPDATE }
    }
}