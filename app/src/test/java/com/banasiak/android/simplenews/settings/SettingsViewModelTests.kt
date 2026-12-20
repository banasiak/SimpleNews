package com.banasiak.android.simplenews.settings

import app.cash.turbine.test
import com.banasiak.android.simplenews.MainDispatcherRule
import com.banasiak.android.simplenews.data.Feed
import com.banasiak.android.simplenews.data.FeedRepository
import com.banasiak.android.simplenews.data.FetchError
import com.banasiak.android.simplenews.data.FetchState
import com.banasiak.android.simplenews.data.SettingsStore
import com.banasiak.android.simplenews.data.UpdateInterval
import com.banasiak.android.simplenews.data.UpdateSettings
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

@ExtendWith(MainDispatcherRule::class)
class SettingsViewModelTests {
  private val repository =
    mockk<FeedRepository> {
      every { feeds } returns MutableStateFlow(listOf(Feed(1, "https://a.com/", "A"), Feed(2, "https://b.com/", "B")))
      every { fetchStates } returns MutableStateFlow(mapOf(1L to FetchState(1, error = FetchError.NOT_FOUND)))
    }
  private val settings =
    mockk<SettingsStore>(relaxed = true) {
      every { updates } returns MutableStateFlow(UpdateSettings(UpdateInterval.HOURS_4, true))
    }

  @Test
  fun `shows the settings and counts the feeds`() =
    runTest {
      SettingsViewModel(repository, settings).stateFlow.value shouldBeEqualTo
        SettingsState(loading = false, interval = UpdateInterval.HOURS_4, wifiOnly = true, feedCount = 2, brokenCount = 1)
    }

  @Test
  fun `saves changes and opens the feeds`() =
    runTest {
      val vm = SettingsViewModel(repository, settings)
      vm.postAction(SettingsAction.SetInterval(UpdateInterval.MANUAL))
      vm.postAction(SettingsAction.SetWifiOnly(false))
      coVerify { settings.setInterval(UpdateInterval.MANUAL) }
      coVerify { settings.setWifiOnly(false) }
      vm.effectFlow.test {
        vm.postAction(SettingsAction.TapFeeds)
        awaitItem() shouldBeEqualTo SettingsEffect.ToFeeds
      }
    }
}