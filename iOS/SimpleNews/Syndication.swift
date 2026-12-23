import Foundation
#if canImport(FoundationXML)
import FoundationXML
#endif
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

struct FeedCandidate: Identifiable, Sendable {
    var id: URL { url }
    let url: URL
    let title: String
}

struct ParsedFeed: Sendable {
    var title = ""
    var site: URL?
    var articles: [Article] = []
}

enum Syndication {
    private static func download(_ url: URL, wifiOnly: Bool) async throws -> (Data, URL) {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.allowsCellularAccess = !wifiOnly
        configuration.timeoutIntervalForRequest = 15
        configuration.timeoutIntervalForResource = 25
        let session = URLSession(configuration: configuration)
        defer { session.finishTasksAndInvalidate() }
        let (data, response) = try await session.data(from: url)
        guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode),
              let finalURL = http.url, finalURL.scheme == "https", data.count <= 5_000_000 else {
            throw FeedError.response
        }
        return (data, finalURL)
    }

    static func resolve(_ url: URL) async throws -> [FeedCandidate] {
        let (data, base) = try await download(url, wifiOnly: false)
        if let feed = try? parse(data, base: base, feedID: UUID()) {
            return [FeedCandidate(url: base, title: feed.title.isEmpty ? base.host ?? base.absoluteString : feed.title)]
        }
        let html = String(decoding: data, as: UTF8.self)
        var seen = Set<URL>()
        return matches(#"(?is)<link\b[^>]*>"#, in: html).compactMap { tag in
            let attributes = attributes(in: tag)
            guard let rel = attributes["rel"], rel.lowercased().split(whereSeparator: \.isWhitespace).contains("alternate"),
                  let type = attributes["type"]?.lowercased(),
                  ["application/rss+xml", "application/atom+xml", "application/rdf+xml"].contains(type),
                  let href = attributes["href"], let link = webURL(href, relativeTo: base),
                  seen.insert(link).inserted else { return nil }
            return FeedCandidate(url: link, title: attributes["title"] ?? link.absoluteString)
        }
    }

    static func fetch(_ feed: Feed, wifiOnly: Bool) async throws -> ParsedFeed {
        let (data, base) = try await download(feed.url, wifiOnly: wifiOnly)
        return try parse(data, base: base, feedID: feed.id)
    }

    static func parse(_ data: Data, base: URL, feedID: UUID) throws -> ParsedFeed {
        let delegate = FeedXML(base: base, feedID: feedID)
        let parser = XMLParser(data: data)
        parser.shouldResolveExternalEntities = false
        parser.delegate = delegate
        guard parser.parse(), delegate.recognized else { throw FeedError.format }
        return delegate.feed
    }
}

private final class FeedXML: NSObject, XMLParserDelegate {
    struct Element { var name: String; var text = "" }
    struct Entry {
        var id = ""
        var title = ""
        var summary = ""
        var url: URL?
        var image: URL?
        var published: Date?
        var updated: Date?
    }
    let base: URL
    let feedID: UUID
    var feed = ParsedFeed()
    var recognized = false
    private var elements: [Element] = []
    private var entry: Entry?

    init(base: URL, feedID: UUID) {
        self.base = base
        self.feedID = feedID
    }

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?,
                qualifiedName: String?, attributes: [String: String]) {
        let name = elementName.lowercased()
        if elements.isEmpty { recognized = ["rss", "feed", "rdf:rdf"].contains(name) }
        elements.append(Element(name: name))
        if (name == "item" || name == "entry") && entry == nil {
            entry = Entry()
        }
        let parent = elements.dropLast().last?.name
        if name == "link", let href = attributes["href"] {
            let rel = attributes["rel"] ?? "alternate"
            if rel == "alternate", ["item", "entry"].contains(parent ?? ""), entry?.url == nil {
                entry?.url = webURL(href, relativeTo: base, secure: false)
            } else if rel == "alternate", parent == "feed", feed.site == nil {
                feed.site = webURL(href, relativeTo: base)
            } else if rel == "enclosure", attributes["type"]?.hasPrefix("image/") == true, entry?.image == nil {
                entry?.image = webURL(href, relativeTo: base)
            }
        }
        let imageType = attributes["type"]?.hasPrefix("image/") == true || attributes["medium"] == "image"
        if name == "media:thumbnail" || (["media:content", "enclosure"].contains(name) && imageType),
           entry?.image == nil, let url = attributes["url"] {
            entry?.image = webURL(url, relativeTo: base)
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) {
        guard !elements.isEmpty else { return }
        elements[elements.count - 1].text += string
    }

    func parser(_ parser: XMLParser, foundCDATA data: Data) {
        self.parser(parser, foundCharacters: String(decoding: data, as: UTF8.self))
    }

    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName: String?) {
        guard let element = elements.popLast() else { return }
        let text = element.text.trimmingCharacters(in: .whitespacesAndNewlines)
        let parent = elements.last?.name
        if element.name == "item" || element.name == "entry" {
            if let item = entry, let url = item.url ?? (item.id.contains("://") ? webURL(item.id, relativeTo: base, secure: false) : nil) {
                feed.articles.append(Article(
                    id: "\(feedID.uuidString)|\(item.id.isEmpty ? url.absoluteString : item.id)",
                    feedID: feedID, title: item.title.isEmpty ? url.absoluteString : item.title,
                    summary: item.summary, url: url, image: item.image, date: item.published ?? item.updated ?? Date()
                ))
            }
            entry = nil
        } else if parent == "item" || parent == "entry" {
            switch element.name {
            case "title": entry?.title = plainText(text)
            case "link": if !text.isEmpty { entry?.url = webURL(text, relativeTo: base, secure: false) }
            case "guid", "id": entry?.id = text
            case "pubdate", "published", "dc:date": entry?.published = feedDate(text)
            case "updated": entry?.updated = feedDate(text)
            case "description", "summary", "content:encoded", "content":
                if entry?.summary.isEmpty == true { entry?.summary = String(plainText(text).prefix(500)) }
                if entry?.image == nil, let tag = matches(#"(?is)<img\b[^>]*>"#, in: text).first,
                   let source = attributes(in: tag)["src"] {
                    entry?.image = webURL(source, relativeTo: base)
                }
            default: break
            }
        } else if entry == nil, ["channel", "feed"].contains(parent ?? "") {
            if element.name == "title" { feed.title = plainText(text) }
            if element.name == "link", !text.isEmpty { feed.site = webURL(text, relativeTo: base) }
        } else if !elements.isEmpty {
            elements[elements.count - 1].text += " " + text
        }
    }
}

private func feedDate(_ text: String) -> Date? {
    let iso = ISO8601DateFormatter()
    if let date = iso.date(from: text) { return date }
    iso.formatOptions.insert(.withFractionalSeconds)
    if let date = iso.date(from: text) { return date }
    let formatter = DateFormatter()
    formatter.locale = Locale(identifier: "en_US_POSIX")
    formatter.timeZone = TimeZone(secondsFromGMT: 0)
    for format in ["EEE, dd MMM yyyy HH:mm:ss Z", "dd MMM yyyy HH:mm:ss Z", "yyyy-MM-dd"] {
        formatter.dateFormat = format
        if let date = formatter.date(from: text) { return date }
    }
    return nil
}

private func matches(_ pattern: String, in text: String) -> [String] {
    guard let regex = try? NSRegularExpression(pattern: pattern) else { return [] }
    return regex.matches(in: text, range: NSRange(text.startIndex..., in: text)).compactMap {
        Range($0.range, in: text).map { String(text[$0]) }
    }
}

private func attributes(in tag: String) -> [String: String] {
    let pattern = #"([\w:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))"#
    guard let regex = try? NSRegularExpression(pattern: pattern) else { return [:] }
    var result: [String: String] = [:]
    for match in regex.matches(in: tag, range: NSRange(tag.startIndex..., in: tag)) {
        guard let key = Range(match.range(at: 1), in: tag),
              let value = (2...4).compactMap({ Range(match.range(at: $0), in: tag) }).first else { continue }
        result[String(tag[key]).lowercased()] = decodeEntities(String(tag[value]))
    }
    return result
}

private func plainText(_ html: String) -> String {
    let withoutTags = html.replacingOccurrences(of: #"(?is)<(?:script|style)\b[^>]*>.*?</(?:script|style)>|<[^>]+>"#,
                                                 with: " ", options: .regularExpression)
    return decodeEntities(withoutTags).split(whereSeparator: \.isWhitespace).joined(separator: " ")
}

private func decodeEntities(_ text: String) -> String {
    let named = ["amp": "&", "lt": "<", "gt": ">", "quot": "\"", "apos": "'", "nbsp": " ",
                 "hellip": "…", "mdash": "—", "ndash": "–", "rsquo": "’", "lsquo": "‘",
                 "ldquo": "“", "rdquo": "”"]
    let pattern = #"&(#x[0-9a-fA-F]+|#[0-9]+|[A-Za-z]+);"#
    let regex = try! NSRegularExpression(pattern: pattern)
    var result = text
    for match in regex.matches(in: text, range: NSRange(text.startIndex..., in: text)).reversed() {
        let token = (text as NSString).substring(with: match.range(at: 1))
        let scalar: UInt32?
        if token.hasPrefix("#x") { scalar = UInt32(token.dropFirst(2), radix: 16) }
        else if token.hasPrefix("#") { scalar = UInt32(token.dropFirst()) }
        else { scalar = nil }
        if let replacement = named[token] ?? scalar.flatMap(UnicodeScalar.init).map(String.init) {
            result = (result as NSString).replacingCharacters(in: match.range, with: replacement)
        }
    }
    return result
}
