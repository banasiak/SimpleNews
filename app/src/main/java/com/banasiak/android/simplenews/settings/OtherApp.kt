package com.banasiak.android.simplenews.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.banasiak.android.simplenews.R

/**
 * The owner's other apps, which settings offers until each one is installed or the user hides it.
 * Hiding saves every package named here, installed or not, so an app added here later is still
 * offered.
 * Each package also has to be named in the manifest's `<queries>`, or settings can't see that it's
 * installed.
 */
enum class OtherApp(
  val packageName: String,
  @param:StringRes val title: Int,
  @param:StringRes val summary: Int,
  @param:DrawableRes val icon: Int
) {
  URL_SANITIZER("com.banasiak.android.simpleshare", R.string.url_sanitizer, R.string.url_sanitizer_summary, R.drawable.ic_url_sanitizer),
  COIN_FLIP("com.banasiak.coinflip", R.string.coin_flip, R.string.coin_flip_summary, R.drawable.ic_coin_flip);

  val listing: String get() = playListing(packageName)
}

/** Returns the address of the Google Play page for the app with [packageName]. */
fun playListing(packageName: String): String = "https://play.google.com/store/apps/details?id=$packageName"