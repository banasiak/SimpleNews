package com.banasiak.android.simplenews.opml

import com.banasiak.android.simplenews.common.httpsUrlOrNull
import com.banasiak.android.simplenews.data.FOLDER_ORDER
import com.banasiak.android.simplenews.data.Feed
import com.banasiak.android.simplenews.data.feedTitle
import com.banasiak.android.simplenews.feed.plainTitle
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.util.IdentityHashMap

/**
 * Reads the feeds in an OPML file, each with the name of the folder directly around it, and at most
 * [limit] of them. Returns null if [text] isn't OPML. jsoup doesn't load external entities, so a
 * hostile file can't either.
 */
fun parseOpml(text: String, limit: Int = Int.MAX_VALUE): List<Feed>? {
  val document = Jsoup.parse(text, Parser.xmlParser())
  if (document.selectFirst("opml") == null) return null
  val feeds = LinkedHashMap<String, Feed>()
  // each folder's name is worked out once, however many feeds it holds
  val folders = IdentityHashMap<Element, String>()
  for (outline in document.select("outline")) {
    if (feeds.size >= limit) break
    val url = httpsUrlOrNull(outline.attributeText("xmlUrl")) ?: continue
    if (url in feeds) continue
    val parent = outline.parent()?.takeIf { it.normalName() == "outline" }
    feeds[url] =
      Feed(
        url = url,
        title = feedTitle(outline.name(), url),
        siteUrl = httpsUrlOrNull(outline.attributeText("htmlUrl")),
        folder = parent?.let { folders.getOrPut(it) { it.name() } }?.ifEmpty { null }
      )
  }
  return feeds.values.toList()
}

/** Writes [feeds] as OPML, with the feeds in a folder nested inside an outline of that name. */
fun writeOpml(title: String, feeds: List<Feed>): String {
  // jsoup's default HTML parser would write xmlUrl as xmlurl, which other readers don't recognize
  val document = Document("").parser(Parser.xmlParser())
  document.outputSettings().syntax(Document.OutputSettings.Syntax.xml).prettyPrint(true)
  val opml = document.appendElement("opml").attr("version", "2.0")
  opml.appendElement("head").appendElement("title").text(title)
  val body = opml.appendElement("body")
  val folders = feeds.groupBy { it.folder }
  folders.keys.sortedWith(FOLDER_ORDER).forEach { folder ->
    val parent = if (folder == null) body else body.appendElement("outline").attr("text", folder).attr("title", folder)
    folders.getValue(folder).forEach { feed ->
      parent
        .appendElement("outline")
        .attr("type", "rss")
        .attr("text", feed.title)
        .attr("title", feed.title)
        .attr("xmlUrl", feed.url)
        .apply { feed.siteUrl?.let { attr("htmlUrl", it) } }
    }
  }
  return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" + document.outerHtml() + "\n"
}

private fun Element.name(): String = plainTitle(attributeText("title").ifBlank { attributeText("text") })

// some apps write xmlurl or XMLURL
private fun Element.attributeText(name: String): String = attributes().getIgnoreCase(name)