package com.banasiak.android.simplenews.settings

import app.cash.turbine.test
import com.banasiak.android.simplenews.MainDispatcherRule
import com.banasiak.android.simplenews.common.BuildInfo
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
  private val buildInfo = BuildInfo(versionCode = 7, packageName = "com.example.news", debug = true)
  private val settings =
    mockk<SettingsStore>(relaxed = true) {
      every { updates } returns MutableStateFlow(UpdateSettings(UpdateInterval.HOURS_4, true))
      every { markReadOnScroll } returns MutableStateFlow(true)
      every { dismissedApps } returns MutableStateFlow(emptySet())
    }

  @Test
  fun `shows the settings and counts the feeds`() =
    runTest {
      SettingsViewModel(repository, settings, buildInfo) { false }.stateFlow.value shouldBeEqualTo
        SettingsState(
          loading = false,
          interval = UpdateInterval.HOURS_4,
          wifiOnly = true,
          markReadOnScroll = true,
          feedCount = 2,
          brokenCount = 1,
          otherApps = OtherApp.entries,
          versionCode = 7,
          debug = true
        )
    }

  @Test
  fun `saves changes and opens the feeds`() =
    runTest {
      val vm = SettingsViewModel(repository, settings, buildInfo) { false }
      vm.postAction(SettingsAction.SetInterval(UpdateInterval.MANUAL))
      vm.postAction(SettingsAction.SetWifiOnly(false))
      vm.postAction(SettingsAction.SetMarkReadOnScroll(false))
      coVerify { settings.setInterval(UpdateInterval.MANUAL) }
      coVerify { settings.setWifiOnly(false) }
      coVerify { settings.setMarkReadOnScroll(false) }
      vm.effectFlow.test {
        vm.postAction(SettingsAction.TapFeeds)
        awaitItem() shouldBeEqualTo SettingsEffect.ToFeeds
      }
    }

  @Test
  fun `opens an app's store listing`() =
    runTest {
      val vm = SettingsViewModel(repository, settings, buildInfo) { false }
      vm.effectFlow.test {
        vm.postAction(SettingsAction.TapOtherApp(OtherApp.URL_SANITIZER))
        awaitItem() shouldBeEqualTo
          SettingsEffect.OpenLink("https://play.google.com/store/apps/details?id=com.banasiak.android.simpleshare")
        vm.postAction(SettingsAction.TapOtherApp(OtherApp.COIN_FLIP))
        awaitItem() shouldBeEqualTo SettingsEffect.OpenLink("https://play.google.com/store/apps/details?id=com.banasiak.coinflip")
      }
    }

  @Test
  fun `opens the released app's store listing, even from a debug build`() =
    runTest {
      val vm = SettingsViewModel(repository, settings, buildInfo.copy(packageName = "com.banasiak.android.simplenews.debug")) { false }
      vm.effectFlow.test {
        vm.postAction(SettingsAction.TapApp)
        awaitItem() shouldBeEqualTo SettingsEffect.OpenLink("https://play.google.com/store/apps/details?id=com.banasiak.android.simplenews")
      }
    }

  @Test
  fun `opens the source code and the hidden website link`() =
    runTest {
      val vm = SettingsViewModel(repository, settings, buildInfo) { false }
      vm.effectFlow.test {
        vm.postAction(SettingsAction.TapSourceCode)
        awaitItem() shouldBeEqualTo SettingsEffect.OpenLink("https://github.com/banasiak/SimpleNews")
        vm.postAction(SettingsAction.TapFootnote)
        awaitItem() shouldBeEqualTo SettingsEffect.OpenInTab("https://www.banasiak.com")
      }
    }

  @Test
  fun `offers only the apps that aren't installed`() =
    runTest {
      val installed = mutableSetOf<String>()
      val vm = SettingsViewModel(repository, settings, buildInfo) { it in installed }
      vm.stateFlow.value.otherApps shouldBeEqualTo listOf(OtherApp.URL_SANITIZER, OtherApp.COIN_FLIP)
      installed += "com.banasiak.android.simpleshare"
      vm.postAction(SettingsAction.Resume)
      vm.stateFlow.value.otherApps shouldBeEqualTo listOf(OtherApp.COIN_FLIP)
      installed += "com.banasiak.coinflip"
      vm.postAction(SettingsAction.Resume)
      vm.stateFlow.value.otherApps shouldBeEqualTo emptyList()
      vm.stateFlow.value.feedCount shouldBeEqualTo 2
    }

  @Test
  fun `hides the section, and saves every app, installed or not`() =
    runTest {
      val installed = mutableSetOf("com.banasiak.coinflip")
      val vm = SettingsViewModel(repository, settings, buildInfo) { it in installed }
      vm.postAction(SettingsAction.DismissOtherApps)
      vm.stateFlow.value.otherApps shouldBeEqualTo emptyList()
      // so uninstalling Coin Flip later doesn't bring the section back
      coVerify(exactly = 1) { settings.dismissApps(setOf("com.banasiak.android.simpleshare", "com.banasiak.coinflip")) }
      installed.clear()
      vm.postAction(SettingsAction.Resume)
      vm.stateFlow.value.otherApps shouldBeEqualTo emptyList()
      // a second tap while the card fades out saves nothing
      vm.postAction(SettingsAction.DismissOtherApps)
      coVerify(exactly = 1) { settings.dismissApps(any()) }
    }

  @Test
  fun `the section stays hidden if other settings change before the save lands, or the save fails`() =
    runTest {
      val states = MutableStateFlow(emptyMap<Long, FetchState>())
      every { repository.fetchStates } returns states
      // the mock's dismissApps never updates dismissedApps, like a save that failed
      val vm = SettingsViewModel(repository, settings, buildInfo) { false }
      vm.postAction(SettingsAction.DismissOtherApps)
      states.value = mapOf(1L to FetchState(1, error = FetchError.NOT_FOUND))
      vm.stateFlow.value.brokenCount shouldBeEqualTo 1
      vm.stateFlow.value.otherApps shouldBeEqualTo emptyList()
    }

  @Test
  fun `a settings update doesn't look up the installed apps again`() =
    runTest {
      val states = MutableStateFlow(emptyMap<Long, FetchState>())
      every { repository.fetchStates } returns states
      var lookups = 0
      val vm = SettingsViewModel(repository, settings, buildInfo) { lookups++ == Int.MIN_VALUE }
      val before = lookups
      // a refresh writes many fetch states while the section is showing
      states.value = mapOf(1L to FetchState(1, error = FetchError.NOT_FOUND))
      vm.stateFlow.value.brokenCount shouldBeEqualTo 1
      vm.stateFlow.value.otherApps shouldBeEqualTo OtherApp.entries
      lookups shouldBeEqualTo before
    }

  @Test
  fun `keeps dismissed apps hidden, and still offers the others`() =
    runTest {
      val dismissed = MutableStateFlow(setOf("com.banasiak.android.simpleshare"))
      every { settings.dismissedApps } returns dismissed
      val vm = SettingsViewModel(repository, settings, buildInfo) { false }
      vm.stateFlow.value.otherApps shouldBeEqualTo listOf(OtherApp.COIN_FLIP)
      vm.postAction(SettingsAction.Resume)
      vm.stateFlow.value.otherApps shouldBeEqualTo listOf(OtherApp.COIN_FLIP)
      dismissed.value = setOf("com.banasiak.android.simpleshare", "com.banasiak.coinflip")
      vm.stateFlow.value.otherApps shouldBeEqualTo emptyList()
    }
}