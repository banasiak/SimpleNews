package com.banasiak.android.simplenews

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.banasiak.android.simplenews.common.ApplicationScope
import com.banasiak.android.simplenews.common.BuildInfo
import com.banasiak.android.simplenews.common.limitSize
import com.banasiak.android.simplenews.work.RefreshScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import timber.log.Timber
import javax.inject.Inject

@HiltAndroidApp
class App : Application(), Configuration.Provider, SingletonImageLoader.Factory {
  @Inject lateinit var buildInfo: BuildInfo

  @Inject lateinit var workerFactory: HiltWorkerFactory

  @Inject lateinit var httpClient: OkHttpClient

  @Inject lateinit var scheduler: RefreshScheduler

  @Inject @ApplicationScope
  lateinit var scope: CoroutineScope

  override val workManagerConfiguration: Configuration
    get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

  override fun onCreate() {
    super.onCreate()
    if (buildInfo.debug) {
      Timber.plant(Timber.DebugTree())
    }
    scope.launch { scheduler.followSettings() }
  }

  override fun newImageLoader(context: PlatformContext): ImageLoader =
    ImageLoader
      .Builder(context)
      .components {
        add(OkHttpNetworkFetcherFactory(callFactory = { httpClient.newBuilder().limitSize(MAX_IMAGE_BYTES).build() }))
      }
      .crossfade(true)
      .build()
}

private const val MAX_IMAGE_BYTES = 5L * 1024 * 1024