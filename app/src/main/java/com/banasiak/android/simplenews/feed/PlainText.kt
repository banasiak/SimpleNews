package com.banasiak.android.simplenews.feed

import com.banasiak.android.simplenews.common.attempt
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

private const val MAX_HTML = 20_000
private const val MAX_TITLE = 300
private const val MAX_SUMMARY = 300

// only tags that format text, so a headline about List<String> keeps its angle brackets
private val FORMATTING_TAG =
  Regex("</?(a|abbr|b|br|cite|code|em|i|p|s|small|span|strong|sub|sup|u)(\\s[^<>]*)?/?>", RegexOption.IGNORE_CASE)

// the line WordPress adds to the end of every article
private val WORDPRESS_FOOTER = Regex("\\s*The post .{1,300} appeared first on .{1,100}$")

// \s alone misses the no-break space that &nbsp; and &#160; decode to
internal val SPACES = Regex("[\\s\\u00A0]+")

/** Returns a headline or a feed name as one line of plain text. */
fun plainTitle(text: String?): String =
  Parser
    .unescapeEntities(text.orEmpty().take(MAX_HTML), false)
    .replace(FORMATTING_TAG, "")
    .replace(SPACES, " ")
    .trim()
    .take(MAX_TITLE)

/**
 * Returns the start of an article's HTML as plain text, or null if it has no text or jsoup can't
 * read it.
 */
fun plainSummary(html: String?): String? =
  // jsoup throws on some malformed markup
  attempt { Jsoup.parse(html.orEmpty().take(MAX_HTML)).text() }
    ?.replace(SPACES, " ")
    ?.trim()
    ?.replace(WORDPRESS_FOOTER, "")
    ?.take(MAX_SUMMARY)
    ?.ifEmpty { null }