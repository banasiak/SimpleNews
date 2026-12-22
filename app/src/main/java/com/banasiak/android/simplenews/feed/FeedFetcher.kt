package com.banasiak.android.simplenews.feed

import com.banasiak.android.simplenews.common.IoDispatcher
import com.banasiak.android.simplenews.data.FetchError
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.coroutines.executeAsync
import timber.log.Timber
import java.io.IOException
import java.nio.charset.Charset
import javax.inject.Inject
import javax.inject.Singleton

sealed class FetchResult {
  data class Success(
    val text: String,
    val url: String,
    val etag: String?,
    val lastModified: String?
  ) : FetchResult()

  data object NotModified : FetchResult()

  data class Failure(val error: FetchError) : FetchResult()
}

/** Downloads feeds and web pages as text, up to [MAX_BYTES] after decompression. */
@Singleton
class FeedFetcher @Inject constructor(
  private val client: OkHttpClient,
  @param:IoDispatcher private val dispatcher: CoroutineDispatcher
) {
  /**
   * Fetches [url]. When [etag] or [lastModified] from an earlier fetch is given, the server can
   * answer [FetchResult.NotModified] instead of sending the same content again.
   */
  suspend fun fetch(url: String, etag: String? = null, lastModified: String? = null): FetchResult {
    val request =
      try {
        Request
          .Builder()
          .url(url)
          .apply {
            // one saved before values were checked would fail every fetch of the feed
            etag?.takeIf { it.sendable() }?.let { header("If-None-Match", it) }
            lastModified?.takeIf { it.sendable() }?.let { header("If-Modified-Since", it) }
          }.build()
      } catch (e: IllegalArgumentException) {
        Timber.d(e, "Not a web address")
        return FetchResult.Failure(FetchError.NOT_FOUND)
      }
    // closing a response can write to the network, so that has to happen on the dispatcher too
    return withContext(dispatcher) {
      try {
        client.newCall(request).executeAsync().use { it.read() }
      } catch (e: IOException) {
        Timber.d(e, "Fetch failed")
        FetchResult.Failure(FetchError.OFFLINE)
      }
    }
  }

  private fun Response.read(): FetchResult =
    when {
      code == 304 -> {
        FetchResult.NotModified
      }
      code == 404 || code == 410 -> {
        FetchResult.Failure(FetchError.NOT_FOUND)
      }
      !isSuccessful -> {
        FetchResult.Failure(FetchError.SERVER)
      }
      body.source().request(MAX_BYTES + 1) -> {
        FetchResult.Failure(FetchError.TOO_LARGE)
      }
      else -> {
        FetchResult.Success(
          text = decode(body.bytes(), body.contentType()?.charset()),
          url = request.url.toString(),
          etag = header("ETag")?.takeIf { it.sendable() },
          lastModified = header("Last-Modified")?.takeIf { it.sendable() }
        )
      }
    }

  companion object {
    const val MAX_BYTES = 10L * 1024 * 1024
  }
}

// OkHttp refuses to send a header value with any other character, such as the é in ETag: "café"
private fun String.sendable(): Boolean = all { it == '\t' || it in ' '..'~' }

private val XML_ENCODING = Regex("^\\s*<\\?xml[^>]*encoding=[\"']([A-Za-z0-9._-]+)[\"']")

/** Decodes [bytes] with the first of: their byte order mark, [declared], the XML declaration, UTF-8. */
internal fun decode(bytes: ByteArray, declared: Charset?): String {
  fun startsWith(vararg mark: Int) = bytes.size >= mark.size && mark.indices.all { bytes[it] == mark[it].toByte() }
  val charset =
    when {
      startsWith(0xEF, 0xBB, 0xBF) -> Charsets.UTF_8
      startsWith(0xFE, 0xFF) || startsWith(0xFF, 0xFE) -> Charsets.UTF_16
      else -> declared ?: xmlCharset(bytes) ?: Charsets.UTF_8
    }
  return String(bytes, charset).removePrefix("\uFEFF")
}

private fun xmlCharset(bytes: ByteArray): Charset? {
  val start = String(bytes, 0, minOf(bytes.size, 200), Charsets.ISO_8859_1)
  val name = XML_ENCODING.find(start)?.groupValues?.get(1) ?: return null
  return try {
    Charset.forName(name)
  } catch (_: IllegalArgumentException) {
    null
  }
}