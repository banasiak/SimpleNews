import SafariServices
import SwiftUI

struct NewsView: View {
    @ObservedObject var store: NewsStore
    @AppStorage("hideRead") private var hideRead = false
    @AppStorage("markReadOnScroll") private var markReadOnScroll = false
    @State private var folder: String?
    @State private var keepVisible = Set<String>()
    @State private var topArticle: String?
    @State private var scrolling = false
    @State private var newIDs = Set<String>()
    @State private var reader: ReaderLink?
    @State private var manageFeeds = false
    @State private var settings = false
    @State private var confirmReadAll = false

    private var folders: [String] {
        Set(store.feeds.map(\.folder).filter { !$0.isEmpty }).sorted()
    }

    private var shownFeeds: [Feed] {
        store.feeds.filter { folder == nil || $0.folder == folder }
    }

    private var timeline: [Article] {
        let ids = Set(shownFeeds.map(\.id))
        return store.articles.filter {
            ids.contains($0.feedID) && $0.date >= store.cutoff && (!hideRead || !$0.read || keepVisible.contains($0.id))
        }
    }

    var body: some View {
        NavigationStack {
            ScrollViewReader { scroll in
                VStack(spacing: 0) {
                    if !folders.isEmpty { folderBar }
                    if timeline.isEmpty {
                        emptyState
                    } else {
                        let articles = timeline
                        let feeds = Dictionary(uniqueKeysWithValues: shownFeeds.map { ($0.id, $0) })
                        ScrollView {
                            LazyVStack(alignment: .leading, spacing: 12) {
                                ForEach(Array(articles.enumerated()), id: \.element.id) { index, article in
                                    VStack(alignment: .leading, spacing: 12) {
                                        if index == 0 || !Calendar.current.isDate(articles[index - 1].date, inSameDayAs: article.date) {
                                            Text(article.date, format: .dateTime.weekday(.wide).month(.abbreviated).day())
                                                .font(.subheadline.weight(.semibold))
                                                .foregroundStyle(.secondary)
                                        }
                                        articleRow(article, feed: feeds[article.feedID])
                                    }
                                    .id(article.id)
                                }
                            }
                            .scrollTargetLayout()
                            .padding(16)
                        }
                        .scrollPosition(id: $topArticle, anchor: .top)
                        .onScrollPhaseChange { _, phase in
                            scrolling = phase == .interacting || phase == .decelerating
                        }
                        .refreshable { await refresh() }
                        .onChange(of: topArticle) { old, new in
                            guard markReadOnScroll, scrolling,
                                  let start = articles.firstIndex(where: { $0.id == old }),
                                  let end = articles.firstIndex(where: { $0.id == new }), end > start else { return }
                            let passed = Set(articles[start..<end].map(\.id))
                            if hideRead { keepVisible.formUnion(passed) }
                            store.setRead(passed, to: true, automatic: true)
                        }
                    }
                }
                .background(Color(uiColor: .systemGroupedBackground))
                .safeAreaInset(edge: .top, spacing: 0) {
                    let count = timeline.filter { newIDs.contains($0.id) }.count
                    if count > 0 {
                        Button {
                            if let first = timeline.first {
                                withAnimation { scroll.scrollTo(first.id, anchor: .top) }
                            }
                            newIDs.removeAll()
                        } label: {
                            Label("\(count) new \(count == 1 ? "article" : "articles")", systemImage: "arrow.up")
                        }
                        .buttonStyle(.borderedProminent)
                        .padding(.vertical, 6)
                    }
                }
            }
            .navigationTitle("Simple News")
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button { manageFeeds = true } label: { Label("Feeds", systemImage: "dot.radiowaves.left.and.right") }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Menu {
                        Button("Refresh", systemImage: "arrow.clockwise") { Task { await refresh() } }
                        Toggle("Hide read articles", isOn: $hideRead)
                        Button("Mark all as read", systemImage: "checkmark.circle") { confirmReadAll = true }
                            .disabled(timeline.isEmpty)
                        Button("Settings", systemImage: "gearshape") { settings = true }
                    } label: { Label("Options", systemImage: "ellipsis.circle") }
                }
            }
        }
        .sheet(isPresented: $manageFeeds) { FeedsView(store: store) }
        .sheet(isPresented: $settings) { SettingsView() }
        .sheet(item: $reader) { SafariReader(url: $0.url).ignoresSafeArea() }
        .confirmationDialog("Mark all visible articles as read?", isPresented: $confirmReadAll, titleVisibility: .visible) {
            Button("Mark All as Read") {
                store.setRead(Set(timeline.map(\.id)), to: true)
                keepVisible.removeAll()
            }
        }
        .onChange(of: hideRead) { keepVisible.removeAll() }
        .onChange(of: folders) { if let folder, !folders.contains(folder) { self.folder = nil } }
        .onChange(of: store.articles.map(\.id)) { previous, current in
            let old = Set(previous)
            if let topArticle, let position = current.firstIndex(of: topArticle), !previous.isEmpty {
                newIDs.formUnion(current[..<position].filter { !old.contains($0) })
            }
            newIDs.formIntersection(current)
        }
        .alert("Simple News", isPresented: Binding(
            get: { store.problem != nil }, set: { if !$0 { store.problem = nil } }
        )) {
            Button("OK") { store.problem = nil }
        } message: { Text(store.problem ?? "") }
    }

    private var folderBar: some View {
        ScrollView(.horizontal) {
            HStack(spacing: 8) {
                folderButton("All", value: nil)
                ForEach(folders, id: \.self) { folderButton($0, value: $0) }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
        }
        .scrollIndicators(.hidden)
        .background(.bar)
    }

    private func folderButton(_ title: String, value: String?) -> some View {
        Button {
            folder = value
            topArticle = nil
            keepVisible.removeAll()
            newIDs.removeAll()
        } label: {
            Text(title)
                .font(.subheadline.weight(.semibold))
                .padding(.horizontal, 14)
                .padding(.vertical, 7)
                .foregroundStyle(folder == value ? Color.white : Color.primary)
                .background(folder == value ? Color.accentColor : Color(uiColor: .tertiarySystemFill), in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(folder == value ? .isSelected : [])
    }

    private var emptyState: some View {
        ScrollView {
            if store.refreshing {
                ProgressView("Updating feeds…").padding(48)
            } else if store.feeds.isEmpty {
                ContentUnavailableView {
                    Label("No feeds yet", systemImage: "dot.radiowaves.left.and.right")
                } description: {
                    Text("Add a website or import your subscriptions.")
                } actions: {
                    Button("Manage Feeds") { manageFeeds = true }
                }
            } else {
                ContentUnavailableView {
                    Label("You’re caught up", systemImage: "newspaper")
                } description: {
                    Text("Articles from today and yesterday appear here.")
                } actions: {
                    Button("Refresh") { Task { await refresh() } }
                    if store.feeds.contains(where: { $0.error != nil }) {
                        Button("Review Feed Errors") { manageFeeds = true }
                    }
                }
            }
        }
        .defaultScrollAnchor(.center)
        .refreshable { await refresh() }
    }

    private func articleRow(_ article: Article, feed: Feed?) -> some View {
        Button {
            keepVisible.insert(article.id)
            store.setRead([article.id], to: true)
            reader = ReaderLink(url: article.url)
        } label: {
            ArticleCard(article: article, feed: feed)
        }
        .buttonStyle(.plain)
        .simultaneousGesture(DragGesture(minimumDistance: 35).onEnded { drag in
            guard abs(drag.translation.width) > abs(drag.translation.height) * 2,
                  abs(drag.translation.width) > 55 else { return }
            toggleRead(article)
        })
        .contextMenu {
            Button(article.read ? "Mark as unread" : "Mark as read",
                   systemImage: article.read ? "circle" : "checkmark.circle") { toggleRead(article) }
            ShareLink(item: article.url)
        }
        .accessibilityAction(named: Text(article.read ? "Mark as unread" : "Mark as read")) { toggleRead(article) }
    }

    private func toggleRead(_ article: Article) {
        keepVisible.insert(article.id)
        store.setRead([article.id], to: !article.read)
    }

    private func refresh() async {
        keepVisible.removeAll()
        _ = await store.refresh()
    }
}

private struct ArticleCard: View {
    let article: Article
    let feed: Feed?

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                if let host = feed?.site?.host ?? feed?.url.host,
                   let icon = URL(string: "https://\(host)/favicon.ico") {
                    AsyncImage(url: icon) { phase in
                        if let image = phase.image { image.resizable().scaledToFit() }
                        else { Image(systemName: "newspaper") }
                    }
                    .frame(width: 20, height: 20)
                    .accessibilityHidden(true)
                }
                Text(feed?.title ?? "Feed").lineLimit(1)
                Spacer()
                Text(article.date, format: .dateTime.hour().minute())
            }
            .font(.caption)
            .foregroundStyle(.secondary)
            Text(article.title)
                .font(.headline)
                .foregroundStyle(.primary)
            if !article.summary.isEmpty {
                Text(article.summary)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .lineLimit(4)
            }
            if let image = article.image {
                AsyncImage(url: image) { phase in
                    if let image = phase.image {
                        Rectangle().fill(.clear).frame(height: 152)
                            .overlay { image.resizable().scaledToFill() }
                            .clipped()
                            .clipShape(.rect(cornerRadius: 10))
                    }
                }
                .accessibilityHidden(true)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(uiColor: .secondarySystemGroupedBackground), in: .rect(cornerRadius: 16))
        .opacity(article.read ? 0.62 : 1)
        .contentShape(.rect(cornerRadius: 16))
        .accessibilityValue(article.read ? "Read" : "Unread")
    }
}

private struct ReaderLink: Identifiable {
    let url: URL
    var id: URL { url }
}

private struct SafariReader: UIViewControllerRepresentable {
    let url: URL
    func makeUIViewController(context: Context) -> SFSafariViewController { SFSafariViewController(url: url) }
    func updateUIViewController(_ controller: SFSafariViewController, context: Context) {}
}
