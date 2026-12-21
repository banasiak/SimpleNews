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

There are no screenshots yet. Play needs at least two before the app can be published.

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
