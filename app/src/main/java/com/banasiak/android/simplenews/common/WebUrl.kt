package com.banasiak.android.simplenews.common

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Android can't read back a database row of about 2 MB, so a longer address isn't accepted. */
const val MAX_URL_LENGTH = 4_000
private val SCHEME = Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)
private val FEED_SCHEME = Regex("^feed:(//)?(?=.)", RegexOption.IGNORE_CASE)
private const val MAX_SHARED_LENGTH = 10_000
private val WEB_ADDRESS = Regex("https?://\\S+", RegexOption.IGNORE_CASE)

/**
 * Returns [text] as an https address, or null if it isn't a web address. An address without a
 * scheme gets https, and so does a feed: address. http is upgraded.
 */
fun httpsUrlOrNull(text: String?): String? {
  val trimmed = text?.trim()?.replace(FEED_SCHEME, "").orEmpty()
  if (trimmed.isEmpty() || trimmed.length > MAX_URL_LENGTH || trimmed.any { it.isWhitespace() }) return null
  val url = (if (SCHEME.containsMatchIn(trimmed)) trimmed else "https://$trimmed").toHttpUrlOrNull() ?: return null
  return url.upgraded().storable()?.takeIf { '.' in url.host || ':' in url.host }?.toString()
}

/**
 * Returns the first web address in [text] that another app shared, as https, or null if there isn't
 * one. Apps often put a title before the address.
 */
fun sharedAddress(text: String?): String? {
  val start = text?.take(MAX_SHARED_LENGTH) ?: return null
  return httpsUrlOrNull(WEB_ADDRESS.find(start)?.value?.withoutPunctuation() ?: start)
}

// an address can end in a bracket of its own, such as Feed_(disambiguation)
private fun String.withoutPunctuation(): String {
  var end = length
  var extraBrackets = count { it == ')' } - count { it == '(' }
  while (end > 0) {
    val last = this[end - 1]
    if (last !in ".,;!'\")]>") break
    if (last == ')') {
      if (extraBrackets <= 0) break
      extraBrackets--
    }
    end--
  }
  return take(end)
}

/** Resolves [link] against [base], and returns null unless the result is an http or https address. */
fun resolveWebUrl(base: String?, link: String?): HttpUrl? {
  val trimmed = link?.trim().orEmpty()
  if (trimmed.isEmpty() || trimmed.length > MAX_URL_LENGTH) return null
  return (trimmed.toHttpUrlOrNull() ?: base?.toHttpUrlOrNull()?.resolve(trimmed))?.storable()
}

/**
 * Resolves [link] against [base] for an address the app fetches, such as a feed or an image, and
 * upgrades it to https. Returns null unless it's a web address. An article's link opens in the
 * browser as it is, so it uses [resolveWebUrl] instead.
 */
fun resolveHttpsUrl(base: String?, link: String?): String? = resolveWebUrl(base, link)?.upgraded()?.toString()

/** Switches an http address to https, and drops port 80 with it. */
fun HttpUrl.upgraded(): HttpUrl =
  if (isHttps) {
    this
  } else {
    newBuilder().scheme("https").port(if (port == 80) 443 else port).build()
  }

// the address as it's stored, which can be longer than the text it came from
private fun HttpUrl.storable(): HttpUrl? = takeIf { it.toString().length <= MAX_URL_LENGTH }