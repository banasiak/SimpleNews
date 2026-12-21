package com.banasiak.android.simplenews.settings

/** The owner's other apps, which settings offers until each one is installed. */
enum class OtherApp(val packageName: String) {
  URL_SANITIZER("com.banasiak.android.simpleshare"),
  COIN_FLIP("com.banasiak.coinflip");

  val listing: String get() = "https://play.google.com/store/apps/details?id=$packageName"
}