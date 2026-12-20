package com.banasiak.android.simplenews.common

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Android can't read back a database row of about 2 MB, so a longer address isn't accepted. */
const val MAX_URL_LENGTH = 4_000
private val SCHEME = Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)
private val FEED_SCHEME = Regex("^feed:(//)?(?=.)", RegexOption.IGNORE_CASE)

/**
 * Returns [text] as an https address, or null if it isn't a web address. An address without a
 * scheme gets https, and so does a feed: address. http is upgraded.
 */
fun httpsUrlOrNull(text: String?): String? {
  val trimmed = text?.trim()?.replace(FEED_SCHEME, "").orEmpty()
  if (trimmed.isEmpty() || trimmed.length > MAX_URL_LENGTH || trimmed.any { it.isWhitespace() }) return null
  val url = (if (SCHEME.containsMatchIn(trimmed)) trimmed else "https://$trimmed").toHttpUrlOrNull() ?: return null
  return url.upgraded().toString().takeIf { '.' in url.host || ':' in url.host }
}

/** Resolves [link] against [base], and returns null unless the result is an http or https address. */
fun resolveWebUrl(base: String?, link: String?): HttpUrl? {
  val trimmed = link?.trim().orEmpty()
  if (trimmed.isEmpty() || trimmed.length > MAX_URL_LENGTH) return null
  return (trimmed.toHttpUrlOrNull() ?: base?.toHttpUrlOrNull()?.resolve(trimmed))?.takeIf { it.toString().length <= MAX_URL_LENGTH }
}

/** Switches an http address to https, and drops port 80 with it. */
fun HttpUrl.upgraded(): HttpUrl =
  if (isHttps) {
    this
  } else {
    newBuilder().scheme("https").port(if (port == 80) 443 else port).build()
  }