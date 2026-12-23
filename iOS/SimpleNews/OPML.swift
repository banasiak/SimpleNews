import Foundation
#if canImport(FoundationXML)
import FoundationXML
#endif

enum OPML {
    static func decode(_ data: Data) throws -> [Feed] {
        let reader = OutlineReader()
        let parser = XMLParser(data: data)
        parser.shouldResolveExternalEntities = false
        parser.delegate = reader
        guard parser.parse(), reader.isOPML else { throw CocoaError(.fileReadCorruptFile) }
        return reader.feeds
    }

    static func encode(_ feeds: [Feed]) -> Data {
        func escape(_ text: String) -> String {
            text.replacingOccurrences(of: "&", with: "&amp;")
                .replacingOccurrences(of: "\"", with: "&quot;")
                .replacingOccurrences(of: "<", with: "&lt;")
                .replacingOccurrences(of: ">", with: "&gt;")
        }
        func outline(_ feed: Feed) -> String {
            let title = escape(feed.title)
            let site = feed.site.map { " htmlUrl=\"\(escape($0.absoluteString))\"" } ?? ""
            return "<outline type=\"rss\" text=\"\(title)\" title=\"\(title)\" xmlUrl=\"\(escape(feed.url.absoluteString))\"\(site)/>"
        }
        let groups = Dictionary(grouping: feeds, by: \.folder)
        let body = groups.keys.sorted().map { folder in
            let entries = groups[folder, default: []].map(outline).joined(separator: "\n")
            return folder.isEmpty ? entries : "<outline text=\"\(escape(folder))\" title=\"\(escape(folder))\">\n\(entries)\n</outline>"
        }.joined(separator: "\n")
        return Data("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<opml version=\"2.0\"><head><title>Simple News</title></head><body>\n\(body)\n</body></opml>\n".utf8)
    }
}

private final class OutlineReader: NSObject, XMLParserDelegate {
    var feeds: [Feed] = []
    var isOPML = false
    private var elements: [String] = []
    private var folders: [String?] = []

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?,
                qualifiedName: String?, attributes: [String: String]) {
        let name = elementName.lowercased()
        if elements.isEmpty { isOPML = name == "opml" }
        elements.append(name)
        guard name == "outline", elements.contains("body") else { return }
        let attributes = Dictionary(attributes.map { ($0.key.lowercased(), $0.value) }, uniquingKeysWith: { first, _ in first })
        let title = attributes["title"] ?? attributes["text"] ?? ""
        if let address = attributes["xmlurl"], let url = webURL(address) {
            feeds.append(Feed(url: url, title: title.isEmpty ? url.host ?? address : title,
                              site: attributes["htmlurl"].flatMap { webURL($0) },
                              folder: folders.compactMap { $0 }.joined(separator: " / ")))
            folders.append(nil)
        } else {
            folders.append(title.isEmpty ? nil : title)
        }
    }

    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName: String?) {
        if elements.last == "outline", elements.contains("body") { _ = folders.popLast() }
        _ = elements.popLast()
    }
}
