package com.banasiak.android.simplenews.common

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import okio.GzipSink
import okio.buffer
import org.amshove.kluent.shouldBeEqualTo
import org.amshove.kluent.shouldBeGreaterThan
import org.amshove.kluent.shouldBeLessThan
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.random.Random

class SizeLimitTests {
  private val server = MockWebServer()

  private val client = OkHttpClient.Builder().limitSize(LIMIT).build()

  @BeforeEach
  fun start() = server.start()

  @AfterEach
  fun stop() = server.close()

  private fun call() = client.newCall(Request(server.url("/image"))).execute()

  private fun gzip(bytes: ByteArray) = Buffer().also { buffer -> GzipSink(buffer).buffer().use { it.write(bytes) } }

  @Test
  fun `a body within the limit reads in full`() {
    server.enqueue(MockResponse.Builder().body("x".repeat(LIMIT.toInt())).build())
    call().use { it.body.string() shouldBeEqualTo "x".repeat(LIMIT.toInt()) }
  }

  @Test
  fun `a declared size over the limit fails before the body is read`() {
    server.enqueue(MockResponse.Builder().body("x".repeat(LIMIT.toInt() + 1)).build())
    assertThrows<TooLargeException> { call() }
  }

  @Test
  fun `an undeclared size fails once reading passes the limit`() {
    // chunked, so the server sends no Content-Length
    server.enqueue(MockResponse.Builder().chunkedBody(Buffer().writeUtf8("x".repeat(LIMIT.toInt() + 1)), 16).build())
    call().use { response ->
      response.body.contentLength() shouldBeEqualTo -1L
      assertThrows<TooLargeException> { response.body.string() }
    }
  }

  @Test
  fun `a compressed body declared over the limit fails before it's read, and isn't requested again`() {
    // random bytes don't compress, so the declared size stays over the limit
    val body = gzip(Random(1).nextBytes(LIMIT.toInt() * 2))
    body.size shouldBeGreaterThan LIMIT
    server.enqueue(MockResponse.Builder().body(body).addHeader("Content-Encoding", "gzip").build())
    assertThrows<TooLargeException> { call() }
    server.requestCount shouldBeEqualTo 1
  }

  @Test
  fun `a small compressed body fails once it decompresses past the limit`() {
    val body = gzip("x".repeat(LIMIT.toInt() * 20).toByteArray())
    body.size shouldBeLessThan LIMIT
    server.enqueue(MockResponse.Builder().body(body).addHeader("Content-Encoding", "gzip").build())
    call().use { response -> assertThrows<TooLargeException> { response.body.string() } }
  }

  private companion object {
    const val LIMIT = 100L
  }
}