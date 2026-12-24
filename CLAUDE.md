# CLAUDE.md

Notes for coding agents. The README describes what the app does and how to build it.

## Build and test

- Run `./gradlew :app:format`, then `./gradlew :app:check`, as two commands.
- One test class: `./gradlew :app:testDebugUnitTest --tests "*FeedRepositoryTests*"`.
- Lint should report no errors. Its "newer version" warnings for Kotlin are expected: Hilt's
  annotation processor rejected Kotlin 2.5.0's metadata on 2026-12-19. Try again when Hilt is
  bumped.
- A debug build has its own ID, `com.banasiak.android.simplenews.debug`, so it installs beside the
  Play release. Its launcher icon comes from `src/debug/res`, which lays a red DEBUG band over the
  shipped foreground. The themed (monochrome) icon is its own vector, with the newspaper cut away
  under a partly see-through band, because a themed icon has a single tint. The band itself,
  `ic_launcher_debug_badge`, lives in `src/main/res`, because the About card in settings draws it
  over its own copy of the icon in a debug build.
- The Play listing's text and images are in `store/`, and `store/README.md` says how each is made
  and checked. `store/scripts/render.py` draws the store icon and the feature graphic from the
  launcher icon's vectors, so rerun it after changing the launcher icon.
- Room writes its schemas to `app/schemas/`. Commit them, because a later migration can only be
  written and tested against the schema it starts from.

## Architecture

The app follows the `android-house-style` skill: one package per screen (`main/`, `settings/`,
`feeds/`), each with a `*State.kt`, a ViewModel and a Screen/View pair. `feed/`, not to be confused
with `feeds/`, fetches and parses feeds and web pages. `data/` has the databases, the settings and
`FeedRepository`, which is the only class the ViewModels and the worker use to reach feeds and
articles. `opml/` reads and writes OPML, and `work/` runs the background updates.

- **There are two databases because only one is backed up.** `feeds.db` holds the subscriptions.
  `articles.db` holds articles, read marks and each feed's `FetchState`. If a backup restored an
  ETag without the articles, the server would answer "not modified" and the list would stay empty.
  So nothing that describes a past fetch belongs in `feeds.db`.
- **`feeds.db` doesn't use a write-ahead log,** because the backup rules name that one file.
- **Backups hold only `feeds.db` and the settings file.** `backup_rules.xml` covers Android 11 and
  lower, and `data_extraction_rules.xml` covers later versions, so change both together. A cloud
  backup needs end-to-end encryption.
- **A refresh saves a feed's articles before its ETag.** In the other order, a crash between the two
  would lose the articles.
- **A refresh checks that a feed's address is still the one it fetched before saving anything**
  (`ifCurrent`). The user can change the address mid-fetch, and the old address's ETag could make
  the new one answer "not modified".
- **A new install follows the owner's blog** (`DefaultFeeds`), added by Room's create callback for
  `feeds.db`. Room calls it only when it creates the file, so a restored backup keeps its own
  feeds, and a user who removes the blog doesn't get it back. The owner is fine with a restored
  backup leaving the blog out.
- **A folder is only a name on its feeds.** There's no folder table, so a folder disappears with its
  last feed.
- **When every feed fails to connect, the phone is treated as offline** (`FeedHealth.kt`), and no
  feed is reported as broken.
- **An article with no usable date is dated when the app first sees it** (`dateGuessed`). Its row
  stays after it's too old to show, for as long as the feed serves it. Otherwise it would come back
  as new after every cleanup. A date in the future counts as unusable.
- **A feed keeps at most 1,000 articles** (`ArticleDao.MAX_PER_FEED`). A refresh saves only the
  first 1,000 it parses. `merge` deletes all but the newest 1,000 before it loads the feed's rows,
  and after it saves, deletes what the feed no longer serves first. Undated articles from one
  refresh share a time, so deleting by date alone could drop one the feed still serves, and it
  would come back as new and unread.
  Undated articles with new links at every refresh would otherwise grow the table without limit,
  and every refresh loads all of a feed's rows. On a Pixel 9a, a 10 MB feed of them crashed the
  app from its second refresh on. Real feeds keep far fewer, because dated articles older than
  yesterday are left out. The 82 feeds in `feeds.opml` serve at most 1,490 items, nearly all old.
- **The app's `OkHttpClient` refuses plain HTTP,** including a redirect to it, and Coil shares that
  client. Feed and image addresses are upgraded to HTTPS in `common/WebUrl.kt`.
- **Downloads have size limits.** `FeedFetcher` stops feeds and web pages at 10 MB. Coil's copy of
  the client adds `SizeLimit` through `limitSize`, which stops an image at 5 MB, so a hostile feed
  can't make the phone download a huge file. Both limits count the bytes after decompression. An
  imported OPML file stops at 2 MB (`UriDocumentStore`) and 5,000 feeds (`FeedsViewModel`). The
  image limit also refuses a compressed image whose declared size is already over 5 MB. An image
  with no declared size can still cost up to 5 MB each time it's shown, because Coil doesn't
  remember failures.
- **A website page is read only to the end of its `<head>`** (`headLinks` in `feed/SitePage.kt`),
  both for its logo and for its feeds when a site is added. It streams the page with jsoup's
  `StreamParser`, and stops where the head ends, after the first million characters, or after 500
  links. Parsing a whole page can take jsoup hundreds of times the page's size in memory for nested
  tags. On a Pixel 9a, where an app gets 256 MB, a 7 MB page of them crashed the app, and so did
  sharing a link to one. Standard feed and icon links belong in the head. On 72 real pages, the
  head gave the same feeds and logo as the whole page on all but CNX Software. It puts a `<div>` in
  its head, which ends the head under HTML's rules, so the owner accepted that it can only be added
  by its feed's own address, and gets its favicon.
  YouTube puts a channel's feed link in the body, so its pages are parsed whole
  (`WHOLE_PAGE_HOSTS`). Only a site's own markup is trusted that way, and the host is matched
  exactly, after redirects. Nested tags are what make a body dangerous: jsoup keeps every open one
  until the page ends, so streaming a body wouldn't help.
  Once an element is read, its parent is cleared, and the nodes after the element are put back.
  Without that, a megabyte of nested tags in a `<template>` kept 158 MB on the JVM. Removing only
  the element left the text and comments beside it, which the stream never hands over, and jsoup
  then renumbered a longer list at every removal: a megabyte of `<meta> ` took 19.5 seconds.
  Removing the leftovers one by one renumbered the rest each time too, and a run of 140,000
  comments took 13.6 seconds. The nodes after the element have to go back, because the parser
  reads ahead, and those elements haven't come out of the stream yet. Clearing the parent without
  them lost links.
  The logo search saves the check as a failure before it fetches, so a page that ends the app is
  tried again after a day, not at every refresh.
- **A feed gets 10 seconds to be read** (`RssFeedParser`). Past that it's marked "took too long to
  read" (`FetchError.TOO_SLOW`), and the time is saved in `FetchState.slowAt`. The feed isn't
  fetched again for a day, whatever it serves. The XML parser's time grows with the square of the
  depth, and RSS-Parser runs slow regular expressions over the feed's text, so a hostile feed could
  otherwise keep every refresh busy for as long as Android allowed. RSS-Parser can't be stopped
  partway, so a parse past its limit is left running on its own coroutine scope until it ends, and
  nothing in the app can stop it sooner. Its permit is released at the limit, so the other feeds go
  on. That's why the wait doesn't depend on what the feed serves: an earlier version skipped the
  feed only while it served the same text, and a feed that changed at every fetch left another
  parse running each time, until the app ran out of memory at the 16th pull to refresh. A time in
  the future doesn't count, so setting the clock back can't make the wait last longer. On a Pixel
  9a, the slowest of 45 real feeds took 269 ms, CISA's 3 MB feed. The time is measured on the
  parser's dispatcher, because a test's virtual clock would end the wait at once. The wait is 100
  slices of a tenth of a second, because Android freezes an app soon after the user leaves it, and
  no clock stops for that. One long timeout expired during a freeze, and a feed that reads in 3.2
  seconds was marked too slow after 13 seconds frozen. A slice that expires during a freeze ends
  when the app wakes, so a freeze costs one slice at most. CPU time would leave the freeze out
  exactly, but RSS-Parser picks its own threads, and the process's total includes the other parses.
- **Every jsoup parse is inside `attempt`** (`plainSummary`, `pageLinks` in `feed/SitePage.kt`, and
  `read` in `FeedsViewModel`, which calls `parseOpml`). jsoup throws on some malformed markup. In an
  article, that stopped every refresh, so a bad article is saved without its summary, and a bad page
  counts as one without links. Anyone who can post HTML into a feed can send such markup, not only
  the feed's owner.
- **One feed's unexpected error is caught for that feed alone** (`mapConcurrently` in
  `FeedRepository`), in a refresh and in the logo search. Without it, the error cancelled every
  other feed's fetch, and the same feed did it again at every refresh. The failed feed keeps its
  last status, and the error is logged only in a debug build. An `OutOfMemoryError` isn't caught.
- **The HTTP client's first interceptor turns any unexpected exception into an `IOException`**
  (`provideHttpClient` in `AppModule`). OkHttp throws something other than an `IOException` for some
  responses. On an async call it then throws that again on its own thread, where nothing can catch
  it, and Android ends the app. Coil shares the client, so one picture in an article crashed the app
  at every launch, before the user could reach Settings. An `IOException` is only reported, so the
  feed or the picture just fails. The interceptor has to stay first, ahead of the extra
  interceptors, so that it wraps every later step, OkHttp's own included.
- **The HTTP client takes extra interceptors from an `@ExtraInterceptors` set,** which is empty in
  the app. Only the store's screenshot copy adds one, `DemoDates` in `store/screenshot-copy/src`,
  which moves the blog's newest posts onto yesterday and today. That code isn't compiled by the
  normal build or checked by ktlint, so after changing the client or the qualifier, build the copy
  with `store/scripts/screenshots.sh`, or with the init script it uses.
- **Fetching runs entirely on the IO dispatcher, closing the response included.** On HTTP/2, closing
  a response that wasn't fully read writes to the network, and Android ends an app that does that on
  the main thread. The unit tests' server speaks HTTP/1.1 and never showed it.
- **Links in a feed are untrusted.** `resolveWebUrl` lets through only `http` and `https`, so a feed
  can't open another app with a scheme such as `intent:`.
- **Any app can share a link to `AddFeedActivity`.** The link is looked up right away, to list the
  site's feeds, but nothing is saved until the user taps Add. The owner accepted that another app
  can make the phone request an HTTPS address this way. A typed address isn't looked up until Add,
  since a half-typed one can be a different site.
- **Both activities drop their intent's extras before anything reads them** (`MainActivity` and
  `AddFeedActivity`). A ViewModel's saved state starts from them, so another app could send a value
  of the wrong type under the state's key, or one of a class the app doesn't have, and either one
  crashed the app. `AddFeedActivity` reads only the shared text or file first. A feature that sends
  `MainActivity` an extra has to change this, or the extra will be gone.
- **Another app can open or share an OPML file to `AddFeedActivity`,** which asks before importing
  it. Feed readers type OPML as `text/x-opml`, but Android doesn't know `.opml`, so the Files app
  sends it as `application/octet-stream` at an address with no name in it, and a name pattern can't
  match. So every unknown file opened from a `content://` address is offered, the way Google Wallet
  and the Google app do it, and the import reads it as OPML or says it can't. A share has no address
  to tell by, so only `text/x-opml` is offered there. Only `content://` addresses are read, because
  a `file://` one could name the app's own private files. A path pattern is ignored unless the
  filter also names a host, which is how the Google app's filter for 3D models matches any unknown
  file. A plain-text share's attachment is ignored, so a link shared with a picture still opens "Add
  a feed". The dialog shows at once, saying "Reading the file…", because a slow provider otherwise
  left an invisible screen taking every tap. Import is enabled 0.7 seconds after the question
  appears, so taps that stop by then can't answer it. Steady tapping past that still can. The dialog
  stays up while the feeds are added. `parseOpml` stops one feed past the import limit, skips
  duplicates as it goes, and cleans each folder's name once. Before that, a 64 KB file with one long
  folder name took 7 seconds on a Pixel 9a, and the time grew with the size.
- **`FeedsViewModel` sends its effects through a buffered `Channel`,** where the other ViewModels
  use a `SharedFlow`. A shared flow drops an effect that no screen is collecting, so an import's
  outcome sent during a rotation was lost, and the invisible import screen stayed open. A smaller
  gap is left (CR-37): an effect is lost if the screen is torn down after its collector takes it and
  before it acts. That was seen only on the JVM, and the owner left it. `MainViewModel` can still
  drop `ShowRefreshFailed` the same way, because a refresh can end during a rotation.
- **Local network addresses are allowed on purpose.** A feed, a shared link or an image in a feed
  can name a host on the phone's own network, such as `192.168.1.1` or a `.local` name, and the app
  will fetch it over HTTPS. The owner decided that isn't an issue, so a security audit shouldn't
  raise it again.
- **Marking articles read by scrolling counts only articles that were on screen** (`ScrollTracker`
  in `main/ScrolledPast.kt`). An article counts when it leaves over the top edge while a card that
  was visible stays visible. Checking for every article above the first visible one would mark the
  articles that a refresh adds above the screen, which the user never saw. Frames drawn while
  nothing is scrolling count for nothing, except the first one after a scroll, which can be the last
  frame of a fling. Hiding read articles or switching folders removes cards above the screen, and
  the list then shifts under it without the user reading past anything. An article marked unread by
  hand isn't marked by scrolling again until the app is closed. That set is saved with the main
  screen's state, so it survives process death. While read articles are hidden, one marked by
  scrolling stays in the list until the list is cleared, like an opened article. Unlike the opened
  ones, those aren't saved with the state (`passed`), because there can be thousands. After process
  death they're read in the database like any other, so they're hidden.
- **The main list saves the article at its top, not just its scroll position** (`ListAnchor`).
  `LazyListState` saves an index. After Android ends the app, read articles that had been kept in
  the list are hidden, so the index points elsewhere, and with read articles hidden the list was
  seen reopening at its top. Once the list has loaded, it scrolls back to that article, or to the
  next one in the list's order (date, then title) if it's gone. It doesn't scroll when the article
  is already on screen, as after a return from Settings or a rotation, where moving it would only
  nudge the list. An empty list ends the restore too, or the saved article would jump the list when
  articles next arrive. Marking articles read by scrolling waits until then, so the jump doesn't
  count as reading past what it skips.
- **The list is held still during a refresh** (`heldDuring` in `main/ArticleWindow.kt`). A refresh
  saves each feed as it arrives, and the database reports every save, so the list used to change
  once per feed. In a test with a real database, three refreshes of 80 feeds changed the list 240
  times without the hold and 3 times with it. Read marks still change during a hold, and deleted
  articles still leave. The list catches up every 10 seconds if the refresh is slow. Fetching 82
  real feeds from the development machine took 7 to 8 seconds, but one stuck feed can take a minute.
  The hold is in the ViewModel, not the repository, so a refresh that Android stops partway keeps
  what it saved.
- **The "12 new" button counts unread articles dated after the newest one that has been on screen**
  (`newArticleCount`). Only that date is saved, so the count still works after Android ends the app.
  An article that arrives late, with a date older than that, isn't counted.
- **The back button and the back gesture share one animation** (`closeScreen` in
  `ui/ScreenTransitions.kt`), because `NavDisplay` can switch between the two when the finger lifts.
- **The pull-to-refresh indicator is Material's expressive
  `PullToRefreshDefaults.LoadingIndicator`,** which Material 3 1.5.0 marks experimental. Check it
  after every Material bump. A ring that filled as feeds finished, and the indicator's version that
  changes shape with progress, were tried and turned down by the owner.
- **The tick on a pull fires only while a finger drags past the threshold** (`ThresholdHaptic` in
  `main/MainScreen.kt`). The indicator also sits at the threshold during a refresh and when it ends,
  animates there for a refresh with no pull, and can be restored there, and none of those should
  tick.
- **`RefreshScheduler` follows the settings from `App.onCreate`,** so nothing else schedules work.
  It sets the schedule at every start, even when nothing changed, and must not check the old one
  first. After the app is swiped away from recents, WorkManager 2.12.0 takes the next start for a
  force stop and reschedules the update that's just starting. Setting the schedule right away gives
  the update a new generation. Without that, or with a delay before it, WorkManager cancels the new
  job as well, Android freezes the app partway through, and no update runs until the app is opened.
  That was seen on a Pixel 9a running Android 17.

## Ideas

- Group articles about the same story. `AI.md` has the research: on-device AI was put off because
  Google's API is a preview, and plain word matching already finds much of the overlap.

## Feeds in the wild

Found by running the parser over a real list of feeds. Each has a unit test:

- CISA writes two-digit years, and some feeds get the weekday wrong.
- Hamel Husain's feed gives several articles the same guid and the site's home page as the link.
- NBC lists some articles twice with the same guid and link.
- Electrek escapes the `&` in image addresses twice.

## Testing

- `feedDatabase()` and `articleDatabase()` in the tests run real SQLite in memory. `ArticleDao` uses
  `@Insert(REPLACE)` rather than `@Upsert`, because `@Upsert` reads the message of an Android
  exception that the unit tests' stub `android.jar` leaves empty.
- `ArticleDatabaseMigrationTests` builds an old `articles.db` by hand from its schema in
  `app/schemas/`, then opens it with Room. Add a case there with each new migration.
- There are no Compose or on-device tests, so check a change to a screen or an intent on a phone.
- `app/src/test/resources/feeds.opml` is a Capy Reader export with the personal details removed.
  Keep names, dates and private feed addresses out of it.
- `parseOpml` ignores the case of attribute names, so a round trip through it can't show that an
  export is valid. Check exports with a strict XML parser.
- kxml2 is a test dependency only. It supplies the `XmlPullParser` that Android has built in.

## Releases

- A release is a commit of its own, "Release version N". It bumps `versionCode` in
  `app/build.gradle.kts`, which the version name follows, and rewrites `store/release_notes.xml`.
  Run `python3 -I store/scripts/check.py` on the notes.
- The owner builds and signs the bundle in Android Studio and uploads it to Google Play. Don't add
  signing to the build. The release commit gets an annotated tag, such as `v3`.
- The screenshots in `store/` are from version 2. Retake them for version 4, as the owner decided.
  Settings has changed since.

## Security audit

An audit of version 2 found eight issues, SR-1 to SR-8. Version 3 fixes SR-1 to SR-6, each in a
commit of its own whose message gives the details. A first round of fixes refused complex XML
before parsing, and read website pages with a link scanner of its own. Checks of that round found
SR-9 to CR-19, mostly ways past those checks, so the owner had them replaced with a time limit on
each feed, and website pages read only to the end of their head, except on YouTube. Later rounds
found two crashes that version 2 has too, each fixed in version 3 in a commit of its own: one
article jsoup can't read stopped every refresh (SR-26), and an unexpected error inside OkHttp ended
the app, from a picture at every launch (SR-28). Opening OPML files from other apps came after
version 3 and had an audit of its own. Its findings are fixed, except SR-36 and CR-37. Still open:

- RSS-Parser runs slow regular expressions over text from the feed. The time limit stops a refresh
  from waiting on them, but the parse it gives up on keeps a processor busy until it ends, once a
  day for each hostile feed. A check in front of the library can be dodged, because the library
  decodes the text first. The owner has decided to fix this upstream rather than replace the
  library. If that stalls, the fallback is a parser of our own on jsoup.
- SR-13: several hostile feeds at once can still run the app out of memory, because up to six
  downloads of up to 10 MB wait in memory for their turn to parse. On the JVM with a 256 MB heap,
  six 10 MB floods failed and three passed. It needs one person to control several of the user's
  feeds. Holding a parse slot from download through parse should fix it, but would cut a refresh to
  two feeds at a time, so the owner left it. A parse past its time limit also gives up its slot
  while it still holds its memory.
- SR-27: another app on the phone can still run the app out of memory, by sharing a link to a slow
  feed over and over. The one-day wait covers only subscribed feeds, so each share leaves another
  parse running past its time limit, and the 15th share ran the app out of memory on a Pixel 9a. It
  needs a hostile app on the phone, so the owner left it. Refusing a lookup while two such parses
  are still running should fix it, which is untested.
- SR-36: another app on the phone can block or crash Simple News by opening many slow or large files
  at once. 64 stalled files used up every IO thread, and three 10 MB files at once ran the app out
  of memory, before an import was capped at 2 MB. Like SR-27, it needs a hostile app on the phone,
  so the owner left it. Reading one file at a time, with a time limit that closes a stalled stream,
  should fix it, which is untested.
- SR-7: the only known advisories were in build tools, and none ships in the app. Check again at
  the next plugin bump.
- SR-8: the repository has no `SECURITY.md`, and GitHub's private vulnerability reporting is off.
  Turning that on is the owner's setting.
- Not checked: a slow feed on battery, whether background updates alone could store enough articles
  to keep the app from opening, and images with huge dimensions.
