import BackgroundTasks
import SwiftUI

@main
@MainActor
struct SimpleNewsApp: App {
    @UIApplicationDelegateAdaptor(NewsAppDelegate.self) private var delegate
    @Environment(\.scenePhase) private var phase
    @AppStorage("refreshMinutes") private var refreshMinutes = RefreshInterval.hourly.rawValue
    @StateObject private var store = NewsStore.shared
    @State private var sharedFeed: EditorRequest?

    var body: some Scene {
        WindowGroup {
            NewsView(store: store)
                .task {
                    loadSharedFeed()
                    if !store.refreshed { await store.refresh() }
                }
                .onChange(of: phase) { _, phase in
                    if phase == .active { loadSharedFeed() }
                    if phase == .background { NewsAppDelegate.schedule() }
                }
                .onChange(of: refreshMinutes) { NewsAppDelegate.schedule() }
                .sheet(item: $sharedFeed, onDismiss: loadSharedFeed) { FeedEditor(store: store, request: $0) }
        }
    }

    private func loadSharedFeed() {
        guard sharedFeed == nil, let folder = ShareInbox.directory,
              let files = try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil) else { return }
        for file in files.filter({ $0.pathExtension == "url" }).sorted(by: { $0.lastPathComponent < $1.lastPathComponent }) {
            guard let address = try? String(contentsOf: file, encoding: .utf8),
                  webURL(address) != nil else { try? FileManager.default.removeItem(at: file); continue }
            do { try FileManager.default.removeItem(at: file) }
            catch { continue }
            sharedFeed = EditorRequest(sharedAddress: address)
            break
        }
    }
}

@MainActor
final class NewsAppDelegate: NSObject, UIApplicationDelegate {
    static var refreshID: String { (Bundle.main.bundleIdentifier ?? "org.simplenews.ios") + ".refresh" }

    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: Self.refreshID, using: .main) { task in
            MainActor.assumeIsolated {
                guard let refresh = task as? BGAppRefreshTask else { task.setTaskCompleted(success: false); return }
                Self.run(refresh)
            }
        }
        return true
    }

    static func schedule() {
        let scheduler = BGTaskScheduler.shared
        let minutes = UserDefaults.standard.object(forKey: "refreshMinutes") as? Int ?? RefreshInterval.hourly.rawValue
        guard minutes > 0 else {
            scheduler.cancel(taskRequestWithIdentifier: refreshID)
            return
        }
        let request = BGAppRefreshTaskRequest(identifier: refreshID)
        request.earliestBeginDate = Date(timeIntervalSinceNow: Double(minutes) * 60)
        do { try scheduler.submit(request) }
        catch { NSLog("Could not schedule Simple News background refresh: %@", error.localizedDescription) }
    }

    private static func run(_ task: BGAppRefreshTask) {
        schedule()
        let wifiOnly = UserDefaults.standard.bool(forKey: "wifiOnly")
        let update = Task {
            let success = await NewsStore.shared.refresh(wifiOnly: wifiOnly)
            task.setTaskCompleted(success: success && !Task.isCancelled)
        }
        task.expirationHandler = { update.cancel() }
    }
}

struct SettingsView: View {
    @Environment(\.dismiss) private var dismiss
    @AppStorage("refreshMinutes") private var minutes = RefreshInterval.hourly.rawValue
    @AppStorage("wifiOnly") private var wifiOnly = false
    @AppStorage("hideRead") private var hideRead = false
    @AppStorage("markReadOnScroll") private var markReadOnScroll = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Reading") {
                    Toggle("Hide read articles", isOn: $hideRead)
                    Toggle("Mark as read while scrolling", isOn: $markReadOnScroll)
                }
                Section {
                    Picker("Background refresh", selection: $minutes) {
                        ForEach(RefreshInterval.allCases) { interval in
                            Text(interval.label).tag(interval.rawValue)
                        }
                    }
                    Toggle("Wi-Fi only", isOn: $wifiOnly).disabled(minutes == 0)
                } footer: {
                    Text("iOS decides when to run background updates. Pull down to refresh at any time.")
                }
                Section("About") {
                    LabeledContent("Version", value: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0")
                    Link("Source code", destination: URL(string: "https://github.com/banasiak/SimpleNews")!)
                }
            }
            .navigationTitle("Settings")
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
    }
}
