import SwiftUI
import UniformTypeIdentifiers

struct FeedsView: View {
    @ObservedObject var store: NewsStore
    @Environment(\.dismiss) private var dismiss
    @State private var editor: EditorRequest?
    @State private var removing: Feed?
    @State private var importing = false
    @State private var exporting = false
    @State private var problem: String?

    var body: some View {
        NavigationStack {
            List {
                let failed = store.feeds.filter { $0.error != nil }
                if !failed.isEmpty {
                    Section("Failed to Update") { ForEach(sorted(failed), content: row) }
                }
                let healthy = Dictionary(grouping: store.feeds.filter { $0.error == nil }, by: \.folder)
                ForEach(healthy.keys.sorted(), id: \.self) { folder in
                    Section(folder.isEmpty ? "Feeds" : folder) {
                        ForEach(sorted(healthy[folder, default: []]), content: row)
                    }
                }
                if store.feeds.isEmpty {
                    ContentUnavailableView("No feeds yet", systemImage: "dot.radiowaves.left.and.right")
                }
                Section {
                    Button("Import OPML", systemImage: "square.and.arrow.down") { importing = true }
                    Button("Export OPML", systemImage: "square.and.arrow.up") { exporting = true }
                        .disabled(store.feeds.isEmpty)
                }
            }
            .navigationTitle("Feeds")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Done") { dismiss() } }
                ToolbarItem(placement: .primaryAction) {
                    Button { editor = EditorRequest() } label: { Label("Add Feed", systemImage: "plus") }
                }
            }
        }
        .sheet(item: $editor) { request in FeedEditor(store: store, request: request) }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.opml, .xml, .plainText]) { result in
            do {
                let url = try result.get()
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                store.add(try OPML.decode(Data(contentsOf: url)))
                Task { await store.refresh() }
            } catch { problem = error.localizedDescription }
        }
        .fileExporter(isPresented: $exporting, document: OPMLDocument(data: OPML.encode(store.feeds)),
                      contentType: .opml, defaultFilename: "Simple News.opml") { result in
            if case .failure(let error) = result { problem = error.localizedDescription }
        }
        .confirmationDialog("Remove this feed?", isPresented: Binding(
            get: { removing != nil }, set: { if !$0 { removing = nil } }
        ), titleVisibility: .visible, presenting: removing) { feed in
            Button("Remove \(feed.title)", role: .destructive) { store.remove(feed) }
        }
        .alert("Feeds", isPresented: Binding(
            get: { problem != nil }, set: { if !$0 { problem = nil } }
        )) { Button("OK") { problem = nil } } message: { Text(problem ?? "") }
    }

    private func sorted(_ feeds: [Feed]) -> [Feed] {
        feeds.sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
    }

    private func row(_ feed: Feed) -> some View {
        Button {
            editor = EditorRequest(feed: feed)
        } label: {
            VStack(alignment: .leading, spacing: 4) {
                Text(feed.title).foregroundStyle(.primary)
                Text(feed.url.absoluteString).font(.caption).foregroundStyle(.secondary)
                if let error = feed.error {
                    Label(error, systemImage: "exclamationmark.circle").font(.caption).foregroundStyle(.red)
                }
            }
        }
        .swipeActions {
            Button("Remove", systemImage: "trash", role: .destructive) { removing = feed }
        }
    }
}

struct EditorRequest: Identifiable {
    let id = UUID()
    var feed: Feed? = nil
    var sharedAddress = ""
}

struct FeedEditor: View {
    @ObservedObject var store: NewsStore
    let request: EditorRequest
    @Environment(\.dismiss) private var dismiss
    @State private var address = ""
    @State private var folder = ""
    @State private var candidates: [FeedCandidate] = []
    @State private var error: String?
    @State private var loading = false
    @State private var lookup: Task<Void, Never>?

    var body: some View {
        NavigationStack {
            Form {
                Section("Address") {
                    TextField("Website or feed URL", text: $address)
                        .textContentType(.URL)
                        .keyboardType(.URL)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .disabled(loading)
                        .onChange(of: address) { candidates = []; error = nil }
                }
                Section("Folder") {
                    TextField("Folder name", text: $folder)
                    let folders = Set(store.feeds.map(\.folder).filter { !$0.isEmpty }).sorted()
                    if !folders.isEmpty {
                        Menu("Choose a Folder") {
                            Button("None") { folder = "" }
                            ForEach(folders, id: \.self) { name in Button(name) { folder = name } }
                        }
                    }
                }
                if loading { ProgressView("Looking for feeds…") }
                if let error { Text(error).foregroundStyle(.red) }
                if !candidates.isEmpty {
                    Section("Choose a Feed") {
                        ForEach(candidates) { candidate in
                            Button {
                                save(candidate)
                            } label: {
                                VStack(alignment: .leading) {
                                    Text(candidate.title)
                                    Text(candidate.url.absoluteString).font(.caption).foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle(request.feed == nil ? "Add Feed" : "Edit Feed")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(request.feed?.url.absoluteString == address ? "Save" : "Find Feed") { submit() }
                        .disabled(loading || address.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
        .onAppear {
            address = request.feed?.url.absoluteString ?? request.sharedAddress
            folder = request.feed?.folder ?? ""
        }
        .onDisappear { lookup?.cancel() }
    }

    private func submit() {
        guard let url = webURL(address) else { error = FeedError.address.localizedDescription; return }
        if let feed = request.feed, feed.url == url {
            save(FeedCandidate(url: feed.url, title: feed.title))
            return
        }
        loading = true
        error = nil
        lookup = Task {
            defer { loading = false }
            do {
                let found = try await Syndication.resolve(url)
                try Task.checkCancellation()
                if found.count == 1, let only = found.first { save(only) }
                else if found.isEmpty { error = FeedError.format.localizedDescription }
                else { candidates = found }
            } catch is CancellationError {
                return
            } catch {
                self.error = error.localizedDescription
            }
        }
    }

    private func save(_ candidate: FeedCandidate) {
        if store.feeds.contains(where: { $0.id != request.feed?.id && $0.url == candidate.url }) {
            error = "You already follow this feed."
            return
        }
        let folder = folder.trimmingCharacters(in: .whitespacesAndNewlines)
        if var feed = request.feed {
            let addressChanged = feed.url != candidate.url
            feed.url = candidate.url
            feed.title = candidate.title
            feed.folder = folder
            if addressChanged { feed.site = nil; feed.error = nil }
            store.update(feed)
        } else {
            store.add([Feed(url: candidate.url, title: candidate.title, folder: folder)])
        }
        dismiss()
        Task { await store.refresh() }
    }
}

private extension UTType {
    static let opml = UTType(importedAs: "org.opml.opml", conformingTo: .xml)
}

private struct OPMLDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.opml, .xml] }
    var data: Data

    init(data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws {
        guard let data = configuration.file.regularFileContents else { throw CocoaError(.fileReadCorruptFile) }
        self.data = data
    }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}
