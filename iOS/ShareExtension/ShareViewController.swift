import UIKit
import UniformTypeIdentifiers

final class ShareViewController: UIViewController {
    private var started = false

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        guard !started else { return }
        started = true
        let item = (extensionContext?.inputItems as? [NSExtensionItem] ?? [])
            .flatMap { $0.attachments ?? [] }
            .first { $0.hasItemConformingToTypeIdentifier(UTType.url.identifier) }
        guard let item else { message("Share a website or a feed URL.", success: false); return }
        item.loadItem(forTypeIdentifier: UTType.url.identifier, options: nil) { [weak self] value, _ in
            let url = (value as? URL) ?? (value as? String).flatMap { URL(string: $0) }
            DispatchQueue.main.async {
                guard let self else { return }
                guard let url, ["http", "https"].contains(url.scheme?.lowercased() ?? "") else {
                    self.message("Share a website or a feed URL.", success: false)
                    return
                }
                do {
                    try ShareInbox.enqueue(url)
                    self.message("Open Simple News to add this feed.", success: true)
                } catch {
                    self.message("The link could not be saved. Check the app group configuration.", success: false)
                }
            }
        }
    }

    private func message(_ message: String, success: Bool) {
        let alert = UIAlertController(title: "Simple News", message: message, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "Done", style: .default) { [weak self] _ in
            if success { self?.extensionContext?.completeRequest(returningItems: nil) }
            else { self?.extensionContext?.cancelRequest(withError: CocoaError(.userCancelled)) }
        })
        present(alert, animated: true)
    }
}
