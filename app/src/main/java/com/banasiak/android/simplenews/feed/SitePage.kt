package com.banasiak.android.simplenews.feed

import com.banasiak.android.simplenews.common.resolveWebUrl
import com.banasiak.android.simplenews.common.upgraded
import org.jsoup.Jsoup

private const val TOUCH_ICON_SIZE = 180

/** The addresses a website's home page gives for its feeds and its logo. */
data class SitePage(val feedUrls: List<String>, val logoUrl: String?, val faviconUrl: String?)

/**
 * Reads [html], which was downloaded from [url]. The favicon is where the site would keep one,
 * whether or not it does.
 */
fun parseSitePage(html: String, url: String): SitePage {
  val document = Jsoup.parse(html, url)

  fun address(link: String) = resolveWebUrl(document.baseUri(), link)?.upgraded()?.toString()
  val links = document.select("link[href][rel]").map { Triple(it.attr("rel").lowercase().split(' '), it, address(it.attr("href"))) }
  val feeds =
    links.filter { (rel, link) ->
      "alternate" in rel && link.attr("type").lowercase().let { it == "application/rss+xml" || it == "application/atom+xml" }
    }
  val icons =
    links.filter { (rel, link, href) ->
      // Coil needs another library to draw SVG
      ("icon" in rel || "apple-touch-icon" in rel || "apple-touch-icon-precomposed" in rel) &&
        href != null && "svg" !in link.attr("type") && !href.substringBefore('?').endsWith(".svg")
    }
  val logo =
    icons.maxByOrNull { (rel, link) ->
      link.attr("sizes").substringBefore('x').toIntOrNull() ?: if ("icon" in rel) 0 else TOUCH_ICON_SIZE
    }
  return SitePage(
    feedUrls = feeds.mapNotNull { it.third },
    logoUrl = logo?.third,
    faviconUrl = address("/favicon.ico")
  )
}