package com.banasiak.android.simplenews.feeds

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import com.banasiak.android.simplenews.common.IoDispatcher
import com.banasiak.android.simplenews.feed.decode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject

/** Reads and writes the files the user picks in Android's file picker. */
interface DocumentStore {
  /** Returns the text of the file at [uri]. Throws [IOException] if it can't be read or is over 10 MB. */
  suspend fun read(uri: String): String

  /** Replaces the contents of the file at [uri]. Throws [IOException] if it can't be written. */
  suspend fun write(uri: String, text: String)
}

class UriDocumentStore @Inject constructor(
  @param:ApplicationContext private val context: Context,
  @param:IoDispatcher private val dispatcher: CoroutineDispatcher
) : DocumentStore {
  override suspend fun read(uri: String): String =
    access(uri) { document ->
      val stream = context.contentResolver.openInputStream(document) ?: throw FileNotFoundException()
      stream.use { decode(it.readUpTo(MAX_BYTES), declared = null) }
    }

  override suspend fun write(uri: String, text: String) =
    access(uri) { document ->
      // "wt" truncates first, so a longer file being replaced leaves nothing behind
      val stream = context.contentResolver.openOutputStream(document, "wt") ?: throw FileNotFoundException()
      stream.use { it.write(text.toByteArray()) }
    }

  // another app serves the file, and can also refuse with a SecurityException
  private suspend fun <T> access(uri: String, block: (Uri) -> T): T =
    withContext(dispatcher) {
      try {
        block(uri.toUri())
      } catch (e: SecurityException) {
        throw IOException(e)
      }
    }

  private fun InputStream.readUpTo(limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
      val count = read(buffer)
      if (count < 0) return output.toByteArray()
      output.write(buffer, 0, count)
      if (output.size() > limit) throw IOException("File is too large")
    }
  }

  private companion object {
    // an OPML file of 5,000 ordinary feeds is well under 1 MB
    const val MAX_BYTES = 2 * 1024 * 1024
  }
}