# Simple News for iOS

A native SwiftUI port of [SimpleNews for Android](https://github.com/banasiak/SimpleNews) at commit `b9bba33`. The iOS app uses system frameworks and targets iPhone and iPad on iOS 18 or later.

## Build on a Mac

1. Open `SimpleNews.xcodeproj` in Xcode 16 or later.
2. Select the shared **SimpleNews** scheme and an iOS simulator, then choose **Run**.
3. For a physical device, select your signing team for both targets. Set a unique `SIMPLE_NEWS_BUNDLE_ID` in `Configuration.xcconfig` and register the corresponding App Group, `group.<bundle-id>`, for both targets.

The share extension queues web addresses for review the next time Simple News opens. Share a page from Safari to **Simple News**, then open the app to find and subscribe to its feed. The shared inbox relies on both targets having the same [App Group](https://developer.apple.com/documentation/technologyoverviews/shared-data).

## What’s included

- RSS and Atom, feed discovery from website URLs, editable subscriptions and folders, failure reporting, and OPML import and export.
- Today’s and yesterday’s articles, with images, summaries, read and unread actions, a hide-read filter, optional mark-read-on-scroll behavior, and an in-app Safari reader.
- Pull-to-refresh and a best-effort background update interval with a Wi-Fi-only option for background requests. iOS chooses when to run each scheduled update. [Apple background task scheduling](https://developer.apple.com/documentation/backgroundtasks/bgtaskrequest/earliestbegindate)
- Local subscriptions, preferences, and a purgeable article cache. Feed requests use HTTPS. There is no account or analytics.

Use OPML to move subscriptions between the Android and iOS apps. The iOS project has only been checked on Windows, so Xcode compilation, signing, and device behavior remain unverified.

The upstream source is public domain under [the Unlicense](LICENSE).
