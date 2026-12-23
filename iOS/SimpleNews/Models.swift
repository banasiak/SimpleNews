import Foundation

struct Feed: Codable, Identifiable, Equatable, Sendable {
    var id = UUID()
    var url: URL
    var title: String
    var site: URL? = nil
    var folder: String = ""
    var error: String? = nil

    static let starter = Feed(
        url: URL(string: "https://blog.banasiak.com/index.xml")!,
        title: "Cesspool of Knowledge",
        site: URL(string: "https://blog.banasiak.com/")!
    )
}

struct Article: Codable, Identifiable, Sendable {
    var id: String
    var feedID: UUID
    var title: String
    var summary: String
    var url: URL
    var image: URL?
    var date: Date
    var read = false
}

enum RefreshInterval: Int, CaseIterable, Identifiable {
    case manual = 0, hourly = 60, fourHours = 240, twelveHours = 720, daily = 1440
    var id: Int { rawValue }
    var label: String {
        switch self {
        case .manual: return "Manually"
        case .hourly: return "Every hour"
        case .daily: return "Every day"
        default: return "Every \(rawValue / 60) hours"
        }
    }
}

enum FeedError: LocalizedError {
    case address, response, format
    var errorDescription: String? {
        switch self {
        case .address: return "Enter a valid website or feed address."
        case .response: return "The server did not return a usable response."
        case .format: return "No RSS or Atom feed was found at that address."
        }
    }
}

func webURL(_ value: String, relativeTo base: URL? = nil, secure: Bool = true) -> URL? {
    let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !trimmed.isEmpty else { return nil }
    let input = base == nil && !trimmed.contains("://") ? "https://" + trimmed : trimmed
    guard let absolute = URL(string: input, relativeTo: base)?.absoluteURL,
          var parts = URLComponents(url: absolute, resolvingAgainstBaseURL: true),
          let scheme = parts.scheme?.lowercased(), ["http", "https"].contains(scheme),
          let host = parts.host, !host.isEmpty, parts.user == nil, parts.password == nil else { return nil }
    parts.scheme = secure ? "https" : scheme
    if secure { parts.fragment = nil }
    return parts.url
}
