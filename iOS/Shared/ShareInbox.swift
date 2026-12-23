import Foundation

enum ShareInbox {
    static var directory: URL? {
        guard let group = Bundle.main.object(forInfoDictionaryKey: "SimpleNewsAppGroup") as? String else { return nil }
        return FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group)?
            .appendingPathComponent("SharedFeeds", isDirectory: true)
    }

    static func enqueue(_ url: URL) throws {
        guard let directory else { throw CocoaError(.fileWriteNoPermission) }
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let filename = "\(Date().timeIntervalSince1970)-\(UUID().uuidString).url"
        try Data(url.absoluteString.utf8).write(to: directory.appendingPathComponent(filename), options: .atomic)
    }
}
