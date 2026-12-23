package com.banasiak.android.simplenews.feed

import com.banasiak.android.simplenews.AppModule
import com.banasiak.android.simplenews.common.BuildInfo
import com.banasiak.android.simplenews.data.FetchError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import okio.ForwardingSource
import okio.GzipSink
import okio.buffer
import org.amshove.kluent.shouldBeEqualTo
import org.amshove.kluent.shouldBeInstanceOf
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class FeedFetcherTests {
  private val server = MockWebServer()
  private lateinit var fetcher: FeedFetcher

  @BeforeEach
  fun start() {
    val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
    val serverCertificates = HandshakeCertificates.Builder().heldCertificate(certificate).build()
    val clientCertificates = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
    server.useHttps(serverCertificates.sslSocketFactory())
    server.start()
    // the app's own client, trusting only the test server
    val client: OkHttpClient =
      AppModule
        .provideHttpClient(BuildInfo(versionCode = 7, packageName = "com.example.news", debug = false), extra = emptySet())
        .newBuilder()
        .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager)
        .build()
    fetcher = FeedFetcher(client, Dispatchers.Unconfined)
  }

  @AfterEach
  fun stop() = server.close()

  private fun url() = server.url("/feed").toString()

  @Test
  fun `returns the text with its validators, and sends them back`() =
    runTest {
      server.enqueue(MockResponse.Builder().body("hello").addHeader("ETag", "e1").addHeader("Last-Modified", "m1").build())
      server.enqueue(MockResponse.Builder().code(304).build())

      fetcher.fetch(url()) shouldBeEqualTo FetchResult.Success("hello", url(), "e1", "m1")
      fetcher.fetch(url(), "e1", "m1") shouldBeEqualTo FetchResult.NotModified

      server.takeRequest().headers["If-None-Match"] shouldBeEqualTo null
      server.takeRequest().headers.run {
        this["If-None-Match"] shouldBeEqualTo "e1"
        this["If-Modified-Since"] shouldBeEqualTo "m1"
      }
    }

  @Test
  fun `a validator that can't be sent back isn't kept, and an old one is skipped`() =
    runTest {
      server.enqueue(MockResponse.Builder().body("hello").addHeaderLenient("ETag", "\"café\"").build())
      server.enqueue(MockResponse.Builder().body("again").build())

      fetcher.fetch(url()) shouldBeEqualTo FetchResult.Success("hello", url(), null, null)
      // a version that saved it would fail every later fetch without sending a request
      fetcher.fetch(url(), "\"café\"", null) shouldBeEqualTo FetchResult.Success("again", url(), null, null)
      server.takeRequest()
      server.takeRequest().headers["If-None-Match"] shouldBeEqualTo null
    }

  @Test
  fun `names the app's version code and package in the User-Agent`() =
    runTest {
      server.enqueue(MockResponse.Builder().body("hello").build())
      fetcher.fetch(url())
      server.takeRequest().headers["User-Agent"] shouldBeEqualTo "SimpleNews/7 (com.example.news)"
    }

  @Test
  fun `maps error codes`() =
    runTest {
      server.enqueue(MockResponse.Builder().code(404).build())
      server.enqueue(MockResponse.Builder().code(520).build())
      fetcher.fetch(url()) shouldBeEqualTo FetchResult.Failure(FetchError.NOT_FOUND)
      fetcher.fetch(url()) shouldBeEqualTo FetchResult.Failure(FetchError.SERVER)
    }

  @Test
  fun `refuses plain http, also from a redirect`() =
    runTest {
      server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "http://example.com/").build())
      fetcher.fetch(url()) shouldBeEqualTo FetchResult.Failure(FetchError.SERVER)
      fetcher.fetch("http://localhost:1/").shouldBeInstanceOf<FetchResult.Failure>()
    }

  @Test
  fun `a small download that decompresses past the limit is refused`() =
    runTest {
      val zipped = Buffer()
      GzipSink(zipped).buffer().use { sink -> repeat(11) { sink.write(ByteArray(1024 * 1024)) } }
      server.enqueue(MockResponse.Builder().addHeader("Content-Encoding", "gzip").body(zipped).build())
      fetcher.fetch(url()) shouldBeEqualTo FetchResult.Failure(FetchError.TOO_LARGE)
    }

  @Test
  fun `closes the response on its own dispatcher, never on the caller's thread`() =
    runTest {
      // on HTTP/2, closing a response that wasn't fully read writes to the network
      var closedOn: String? = null
      val source =
        object : ForwardingSource(Buffer().writeUtf8("error page")) {
          override fun close() {
            closedOn = Thread.currentThread().name
            super.close()
          }
        }
      val client =
        OkHttpClient
          .Builder()
          .addInterceptor { chain ->
            Response
              .Builder()
              .request(chain.request())
              .protocol(Protocol.HTTP_2)
              .code(404)
              .message("")
              .body(source.buffer().asResponseBody())
              .build()
          }.build()
      Executors.newSingleThreadExecutor { Thread(it, "fetch-thread") }.asCoroutineDispatcher().use { dispatcher ->
        FeedFetcher(client, dispatcher).fetch(url()) shouldBeEqualTo FetchResult.Failure(FetchError.NOT_FOUND)
      }
      closedOn.orEmpty().startsWith("fetch-thread") shouldBeEqualTo true
    }

  @Test
  fun `an unexpected error inside OkHttp fails the fetch, and ends no thread`() =
    runTest {
      val uncaught = CopyOnWriteArrayList<Throwable>()
      val handler = Thread.getDefaultUncaughtExceptionHandler()
      Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught += e }
      try {
        // stands in for a response that makes OkHttp throw something other than an IOException
        val failing = Interceptor { throw IllegalStateException() }
        val client =
          AppModule.provideHttpClient(
            BuildInfo(versionCode = 7, packageName = "com.example.news", debug = false),
            extra = setOf(failing)
          )
        FeedFetcher(client, Dispatchers.Unconfined).fetch(url()) shouldBeEqualTo FetchResult.Failure(FetchError.OFFLINE)
        // OkHttp throws again as its thread finishes the call, so wait for its threads to end
        client.dispatcher.executorService.shutdown()
        client.dispatcher.executorService.awaitTermination(5, TimeUnit.SECONDS)
        Thread.sleep(200)
        uncaught shouldBeEqualTo emptyList()
      } finally {
        Thread.setDefaultUncaughtExceptionHandler(handler)
      }
    }

  @Test
  fun `decodes with the mark, then the header, then the XML declaration`() {
    val latin = """<?xml version="1.0" encoding="ISO-8859-1"?>é"""
    decode(latin.toByteArray(Charsets.ISO_8859_1), null) shouldBeEqualTo latin
    decode(latin.toByteArray(), Charsets.UTF_8) shouldBeEqualTo latin
    decode("\uFEFFé".toByteArray(), Charsets.ISO_8859_1) shouldBeEqualTo "é"
    decode("\uFEFFé".toByteArray(Charsets.UTF_16LE), null) shouldBeEqualTo "é"
    decode("é".toByteArray(), null) shouldBeEqualTo "é"
  }
}