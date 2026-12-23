# Simple News

**My spiritual successor to Google Reader, filling a void in my heart that's been there since
2013.**

Simple News is a small RSS reader for Android. It shows yesterday's and today's articles from the
feeds you follow, and nothing older. It runs on Android 10 and later.

## What it does

- Lists articles as cards with the feed's logo and name, the time, the headline, the start of the
  article, and its image. Folder chips narrow the list to one folder.
- Opens an article in a Chrome Custom Tab and grays out its card. Swiping a card, or a long press,
  switches it between read and unread. Read articles can be hidden, and one you just opened stays in
  the list until you refresh or change it.
- Can mark articles as read as they scroll off the top of the list, which is off until you turn it
  on in settings. An article you marked unread yourself isn't marked again until you close the app.
- Updates every feed when you pull to refresh, and in the background as often as you choose. Android
  treats the interval as a minimum, so an update can come later when the phone is idle.
- Keeps the list still during an update, then shows the new articles together. When they arrive
  above the part you're reading, a button says how many there are and takes you to the top.
- Starts a new install with one feed, the developer's blog, which can be removed like any other.
- Adds a feed from its own address or from a website that links to one. Sharing a link to the app
  from a browser does the same. When a website has several feeds, you choose one.
- Changes a feed's folder or address. A folder exists for as long as it has a feed in it.
- Lists the feeds that failed at their last update first, so they're easy to fix or remove.
- Imports and exports OPML, including folders. Opening an OPML file from another app offers to
  import it.

## Privacy and security

- There's no account and no analytics. The app contacts only the feeds, their websites, and the
  servers that host their images.
- Every connection the app makes is HTTPS. An `http` feed address is changed to `https`, and the
  feed fails if its server doesn't support that. Article links open in the browser unchanged.
- Backups hold the feed list and the settings, not articles or read marks. A cloud backup happens
  only when Android can encrypt it end to end.

## Building

You need JDK 21 and the Android SDK.

```bash
./gradlew :app:assembleDebug   # build a debug APK
./gradlew :app:format          # fix code style
./gradlew :app:check           # code style, lint and unit tests
```

Run `format` and `check` as separate commands, `format` first.

A debug build is `com.banasiak.android.simplenews.debug`, with a red DEBUG band on its icon. It
installs beside the version from Google Play rather than over it, and keeps its own feeds and
settings.

## Built with

Kotlin, Jetpack Compose, Navigation 3, Room, DataStore, WorkManager, Hilt, OkHttp, Coil, jsoup, and
[RSS-Parser](https://github.com/prof18/RSS-Parser) by Marco Gomiero. The versions are in
`gradle/libs.versions.toml`.

🤖 Created with [Claude Code](https://claude.com/claude-code), Anthropic's coding agent.

## License

The source code is public domain, via [the Unlicense](LICENSE). Do whatever you want with it. The
libraries the app is built with keep their own licenses.
