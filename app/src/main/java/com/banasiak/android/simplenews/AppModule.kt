package com.banasiak.android.simplenews

import android.content.Context
import androidx.work.WorkManager
import com.banasiak.android.simplenews.common.ApplicationScope
import com.banasiak.android.simplenews.common.BuildInfo
import com.banasiak.android.simplenews.common.DefaultDispatcher
import com.banasiak.android.simplenews.common.DeviceClock
import com.banasiak.android.simplenews.common.ExtraInterceptors
import com.banasiak.android.simplenews.common.InstalledApps
import com.banasiak.android.simplenews.common.IoDispatcher
import com.banasiak.android.simplenews.common.PackageManagerApps
import com.banasiak.android.simplenews.feed.FeedParser
import com.banasiak.android.simplenews.feed.RssFeedParser
import com.banasiak.android.simplenews.feeds.DocumentStore
import com.banasiak.android.simplenews.feeds.UriDocumentStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.ConnectionSpec
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.IOException
import java.time.Clock
import java.time.Duration
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
  @Provides
  fun provideBuildInfo(): BuildInfo = BuildInfo(BuildConfig.VERSION_CODE, BuildConfig.APPLICATION_ID, BuildConfig.DEBUG)

  @Provides
  fun provideClock(): Clock = DeviceClock

  @Provides
  @IoDispatcher
  fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

  @Provides
  @DefaultDispatcher
  fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

  @Singleton
  @Provides
  @ApplicationScope
  fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  @Provides
  fun provideWorkManager(@ApplicationContext context: Context): WorkManager = WorkManager.getInstance(context)

  @Singleton
  @Provides
  fun provideHttpClient(buildInfo: BuildInfo, @ExtraInterceptors extra: Set<@JvmSuppressWildcards Interceptor>): OkHttpClient =
    OkHttpClient
      .Builder()
      // first, so it wraps every step after it, OkHttp's own included. OkHttp can throw something
      // other than an IOException for some responses, and on an async call it then throws that
      // again on its own thread, where nothing can catch it and Android ends the app. An
      // IOException is only reported, so a feed or an image that fails this way just fails
      .addInterceptor { chain ->
        try {
          chain.proceed(chain.request())
        } catch (e: RuntimeException) {
          throw IOException(e)
        }
      }.apply { extra.forEach(::addInterceptor) }
      // leaving out CLEARTEXT makes any plain http request fail, including one from a redirect
      .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
      .followSslRedirects(false)
      .connectTimeout(Duration.ofSeconds(15))
      .readTimeout(Duration.ofSeconds(20))
      .callTimeout(Duration.ofSeconds(60))
      .addInterceptor { chain ->
        val userAgent = "SimpleNews/${buildInfo.versionCode} (${buildInfo.packageName})"
        chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build())
      }.build()
}

@Module
@InstallIn(SingletonComponent::class)
interface BindingsModule {
  @Binds
  fun bindFeedParser(parser: RssFeedParser): FeedParser

  @Binds
  fun bindDocumentStore(store: UriDocumentStore): DocumentStore

  @Binds
  fun bindInstalledApps(apps: PackageManagerApps): InstalledApps

  @Multibinds
  @ExtraInterceptors
  fun extraInterceptors(): Set<Interceptor>
}