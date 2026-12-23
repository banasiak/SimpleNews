import Foundation
import SwiftUI

@MainActor
final class NewsStore: ObservableObject {
    static let shared = NewsStore()
    @Published private(set) var feeds: [Feed]
    @Published private(set) var articles: [Article]
    @Published private(set) var refreshing = false
    @Published private(set) var refreshed = false
    @Published var problem: String?
    private var protectedUnread = Set<String>()
    private let feedsFile: URL
    private let articlesFile: URL

    var cutoff: Date {
        let calendar = Calendar.current
        let today = calendar.startOfDay(for: Date())
        return calendar.date(byAdding: .day, value: -1, to: today) ?? today
    }

    private init() {
        let files = FileManager.default
        let support = files.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        let caches = files.urls(for: .cachesDirectory, in: .userDomainMask)[0]
        feedsFile = support.appendingPathComponent("SimpleNews/subscriptions.json")
        articlesFile = caches.appendingPathComponent("SimpleNews/articles.json")
        do {
            feeds = try JSONDecoder().decode([Feed].self, from: Data(contentsOf: feedsFile))
        } catch {
            feeds = files.fileExists(atPath: feedsFile.path) ? [] : [.starter]
            if files.fileExists(atPath: feedsFile.path) { problem = "Could not read saved subscriptions." }
        }
        articles = (try? JSONDecoder().decode([Article].self, from: Data(contentsOf: articlesFile))) ?? []
        let feedIDs = Set(feeds.map(\.id))
        articles.removeAll { !feedIDs.contains($0.feedID) }
    }

    func add(_ incoming: [Feed]) {
        var known = Set(feeds.map(\.url))
        feeds += incoming.filter { known.insert($0.url).inserted }
        save(feeds, to: feedsFile)
    }

    func update(_ revised: Feed) {
        guard let index = feeds.firstIndex(where: { $0.id == revised.id }) else { return }
        if feeds.contains(where: { $0.id != revised.id && $0.url == revised.url }) {
            problem = "You already follow this feed."
            return
        }
        if feeds[index].url != revised.url {
            articles.removeAll { $0.feedID == revised.id }
            save(articles, to: articlesFile)
        }
        feeds[index] = revised
        save(feeds, to: feedsFile)
    }

    func remove(_ feed: Feed) {
        feeds.removeAll { $0.id == feed.id }
        articles.removeAll { $0.feedID == feed.id }
        save(feeds, to: feedsFile)
        save(articles, to: articlesFile)
    }

    func setRead(_ ids: Set<String>, to read: Bool, automatic: Bool = false) {
        let targets = automatic ? ids.subtracting(protectedUnread) : ids
        if !read { protectedUnread.formUnion(targets) }
        guard articles.contains(where: { targets.contains($0.id) && $0.read != read }) else { return }
        for index in articles.indices where targets.contains(articles[index].id) { articles[index].read = read }
        save(articles, to: articlesFile)
    }

    @discardableResult
    func refresh(wifiOnly: Bool = false) async -> Bool {
        guard !refreshing else { return false }
        refreshing = true
        defer { refreshing = false }
        let snapshot = feeds
        var results: [FeedResult] = []
        // Limit concurrent requests while publishing a single update.
        for start in stride(from: 0, to: snapshot.count, by: 6) {
            guard !Task.isCancelled else { return false }
            let batch = snapshot.dropFirst(start).prefix(6)
            let fetched = await withTaskGroup(of: FeedResult.self) { group in
                for feed in batch {
                    group.addTask {
                        do { return FeedResult(feed: feed, parsed: try await Syndication.fetch(feed, wifiOnly: wifiOnly), error: nil) }
                        catch { return FeedResult(feed: feed, parsed: nil, error: error.localizedDescription) }
                    }
                }
                var batchResults: [FeedResult] = []
                for await result in group { batchResults.append(result) }
                return batchResults
            }
            results += fetched
        }
        guard !Task.isCancelled else { return false }

        var merged = Dictionary(articles.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        var subscriptions = feeds
        for result in results {
            guard let index = subscriptions.firstIndex(where: { $0.id == result.feed.id && $0.url == result.feed.url }) else { continue }
            subscriptions[index].error = result.error
            guard let parsed = result.parsed else { continue }
            if !parsed.title.isEmpty { subscriptions[index].title = parsed.title }
            if let site = parsed.site { subscriptions[index].site = site }
            for var article in parsed.articles {
                if let previous = merged[article.id] { article.read = previous.read }
                merged[article.id] = article
            }
        }
        let oldest = cutoff
        feeds = subscriptions
        articles = merged.values.filter { $0.date >= oldest }.sorted {
            $0.date == $1.date ? $0.id < $1.id : $0.date > $1.date
        }
        refreshed = true
        save(feeds, to: feedsFile)
        save(articles, to: articlesFile)
        return snapshot.isEmpty || results.contains { $0.parsed != nil }
    }

    private func save<T: Encodable>(_ value: T, to url: URL) {
        do {
            try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try JSONEncoder().encode(value).write(to: url, options: .atomic)
        } catch {
            problem = "Could not save changes. \(error.localizedDescription)"
        }
    }
}

private struct FeedResult: Sendable {
    let feed: Feed
    let parsed: ParsedFeed?
    let error: String?
}
