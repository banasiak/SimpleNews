package com.banasiak.android.simplenews.common

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import java.io.IOException

/**
 * Fails any response whose body is larger than [maxBytes]: immediately when the server declares a
 * larger size, and otherwise as soon as reading passes the limit. As an interceptor, it counts the
 * bytes after decompression. As a network interceptor, it sees the size the server declares for a
 * compressed body, which OkHttp removes once it decompresses. [limitSize] adds it as both.
 */
class SizeLimit(private val maxBytes: Long) : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    val response = chain.proceed(chain.request())
    if (response.body.contentLength() > maxBytes) {
      response.close()
      throw TooLargeException(maxBytes)
    }
    return response.newBuilder().body(LimitedBody(response.body, maxBytes)).build()
  }
}

/** Adds [SizeLimit] as both an interceptor and a network interceptor. */
fun OkHttpClient.Builder.limitSize(maxBytes: Long): OkHttpClient.Builder =
  addInterceptor(SizeLimit(maxBytes)).addNetworkInterceptor(SizeLimit(maxBytes))

class TooLargeException(maxBytes: Long) : IOException("Larger than $maxBytes bytes")

private class LimitedBody(private val body: ResponseBody, private val maxBytes: Long) : ResponseBody() {
  private val source: BufferedSource =
    object : ForwardingSource(body.source()) {
      private var total = 0L

      override fun read(sink: Buffer, byteCount: Long): Long {
        val read = super.read(sink, byteCount)
        if (read > 0) {
          total += read
          if (total > maxBytes) throw TooLargeException(maxBytes)
        }
        return read
      }
    }.buffer()

  override fun contentType() = body.contentType()

  override fun contentLength() = body.contentLength()

  override fun source() = source
}