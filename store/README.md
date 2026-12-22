# Play Store assets

Everything the Google Play listing for Simple News is made of, kept beside the code it describes.
Play Console is still where the listing is published. Nothing here uploads anything, and a change
here reaches the store only when it's pasted or uploaded there. The listing is in English only.

| File | What it is | Where it goes in Play Console |
|---|---|---|
| `store_listing.xml` | The app name, short description and full description | The main store listing |
| `release_notes.xml` | What's new in the release being prepared | The release's notes |
| `ic_launcher-playstore.png` | The 512×512 app icon, a 32-bit PNG | The main store listing's app icon |
| `feature_graphic.png` | The 1024×500 banner, a 24-bit PNG with no alpha | The main store listing's feature graphic |
| `screenshots/en-US/1.png`–`4.png` | Four phone screenshots, 24-bit PNGs with no alpha | The main store listing's phone screenshots |

## The listing text

Both XML files hold one block per language, tagged with Play Console's language code. Long text
sits flush against the left margin between indented tags, so that copying it gives exactly what Play
should show. Keep `&`, `<` and `>` out of the text, because XML would need them escaped, and the
escape is what would get pasted.

Check both files before pasting anything:

```bash
python3 -I store/scripts/check.py
```

It confirms that they parse, use Play's language codes, and keep every field within Play's limit:
30 characters for the app name, 80 for the short description, 4000 for the full description and
500 for the release notes. It prints each field's length against its limit, and exits non-zero on
any problem.

- **The short description can't promote the app,** so it doesn't say "no ads". Play flagged that
  phrase in another app's short description. It also allows no emoji.
- **The listing doesn't name Google Reader.** Play's impersonation and intellectual property
  policies forbid implying a relationship with another company's product, and Google's listing
  guidance says not to compare an app with other apps. The README can say it, because it isn't
  store metadata.
- **Describe only what the app does today.** It shows yesterday's and today's articles, not just
  today's.

## The icon and the feature graphic

```bash
CHROMIUM=<headless Chromium launcher> ROBOTO=<directory of Roboto woff2 files> \
  python3 -I store/scripts/render.py
```

`scripts/render.py` draws both images from the launcher icon itself: the paths in
`ic_launcher_foreground.xml` and the `ic_launcher_background` color. So after the launcher icon
changes, rerun it and commit both PNGs. Neither image is edited by hand.

- **The store icon is the visible 72 of the adaptive icon's 108 units, full bleed.** Play applies
  its own mask.
- **The feature graphic's text is set in Roboto,** regular and bold, read as
  `roboto-latin-400-normal.woff2` and `roboto-latin-700-normal.woff2` from `$ROBOTO`. On the
  machine these were first drawn on, that was `@fontsource/roboto` 5.3.0 from CoinFlip2's
  `promo/node_modules/@fontsource/roboto/files`, which npm installed from that project's lockfile.
- **`$CHROMIUM` is a headless Chromium launcher.** These were drawn with Debian's
  `chromium-headless-shell` 141.0.7390.122-1, unpacked and verified the way CoinFlip2's
  `promo/README.md` describes, and run sandboxed. Another Chromium should give the same layout, but
  not necessarily the same bytes.
- ImageMagick turns each screenshot into the PNG type Play asks for, and strips its timestamps, so
  a rerun with the same tools gives the same files.

## Screenshots

```bash
store/scripts/screenshots.sh
```

This takes all four screenshots on the phone adb is connected to, and writes them to
`screenshots/en-US/`. Set `ANDROID_SERIAL` when more than one device is connected, and `OUT` to
write them somewhere else. Leave the phone alone while it runs.

| Shot | Screen |
|---|---|
| 1 | The main screen, opened fresh, with today's and yesterday's articles |
| 2 | The main screen scrolled a little, with the header showing the hour, such as "Today @ 6 AM" |
| 3 | Feeds |
| 4 | Settings, dragged a little so the Reading group and the About card both fit, with the About card showing a release build |

They're the phone's own screen, 1080×2424 on a Pixel 9a, with no device frame, because Play's
guidance says to avoid device imagery. Play allows a long side up to 2.3 times the short side, and
this is 2.24. It needs ImageMagick, Python 3 and the Android SDK.

### The screenshot copy

The script never touches an installed copy of the app. `scripts/screenshots.init.gradle` builds
its own copy, `com.banasiak.android.simplenews.screenshots`, into `build/screenshots`. It's a
release build, so the About card says Release and the icon has no DEBUG band, signed with the debug
key so it installs. It adds `screenshot-copy/src` to the build, and the script installs it fresh,
then uninstalls it at the end.

- **The articles are the owner's blog posts, with the dates moved.** A fresh install follows only
  the blog, and its newest posts are usually older than yesterday. So `DemoDates` in
  `screenshot-copy/src` rewrites the newest nine posts' dates in the blog's feed, as the copy
  downloads it, to between 12 minutes and 33 hours ago. It joins the app's HTTP client through the
  `@ExtraInterceptors` set, which the app itself leaves empty.
- **After 10:30 AM, the dates count back from 10:30 AM instead of from now.** Later in the day, most
  of the nine posts would land on today, and the main screen would have no room left for yesterday.
  Without it, a run at 7 PM failed, waiting for "Yesterday" to appear.
- **The status bar is in System UI's demo mode,** with the same two settings as Developer options'
  "Enable demo mode" and "Show demo mode". The script sets a full Wi-Fi signal and battery and hides
  the notification and status icons. It also turns off the battery's defender state. Without that, a
  phone held at 80% on a charger showed a green battery with a shield beside it, on a Pixel 9a
  running Android 17. The clock shows the phone's time, but never later than 10:30 AM, so it agrees
  with the times on the articles.
- **It switches the phone to dark mode while it runs.** When it exits, including on a failure,
  dark mode and the demo mode settings go back to what they were.

### Known gap

- **Silent mode's crossed-out bell still shows** in the status bar. Demo mode didn't hide it on a
  Pixel 9a running Android 17, whether it was turned on by the script or by Developer options'
  switches. Turn silent mode off before a run for a clean status bar.

