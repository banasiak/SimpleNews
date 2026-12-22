package com.banasiak.android.simplenews.screenshots

import com.banasiak.android.simplenews.common.ExtraInterceptors
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.time.Clock
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Built only into the store's screenshot copy of the app. Moves the newest posts in the owner's
 * blog feed onto yesterday and today, so the main screen has articles to show whenever the
 * screenshots are taken. Everything else in the feed, and every other request, is left alone.
 */
class DemoDates(private val clock: Clock) : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    val request = chain.request()
    val response = chain.proceed(request)
    if (request.url.host != BLOG_HOST || request.url.encodedPath != FEED_PATH || !response.isSuccessful) return response

    // later in the day, the newest posts would all land on today and push yesterday off the
    // screen. screenshots.sh sets the status bar's clock to the same time
    val now = ZonedDateTime.now(clock).let { minOf(it, it.with(SHOT_TIME)) }
    var item = 0
    val feed =
      PUB_DATE.replace(response.body.string()) { match ->
        AGES.getOrNull(item++)?.let { "<pubDate>${DateTimeFormatter.RFC_1123_DATE_TIME.format(now.minus(it))}</pubDate>" }
          ?: match.value
      }
    // without a validator, a later refresh downloads the feed again and gets fresh dates
    return response
      .newBuilder()
      .removeHeader("ETag")
      .removeHeader("Last-Modified")
      .removeHeader("Content-Length")
      .body(feed.toResponseBody(response.body.contentType()))
      .build()
  }

  private companion object {
    const val BLOG_HOST = "blog.banasiak.com"
    const val FEED_PATH = "/index.xml"
    val SHOT_TIME: LocalTime = LocalTime.of(10, 30)
    val PUB_DATE = Regex("<pubDate>[^<]*</pubDate>")

    // how long ago each of the newest posts appears to have been published, newest first
    val AGES =
      listOf(
        Duration.ofMinutes(12),
        Duration.ofMinutes(95),
        Duration.ofHours(4),
        Duration.ofHours(7),
        Duration.ofHours(11),
        Duration.ofHours(16),
        Duration.ofHours(21),
        Duration.ofHours(27),
        Duration.ofHours(33)
      )
  }
}

@Module
@InstallIn(SingletonComponent::class)
object DemoDatesModule {
  @Provides
  @IntoSet
  @ExtraInterceptors
  fun provideDemoDates(clock: Clock): Interceptor = DemoDates(clock)
}
