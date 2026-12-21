package com.banasiak.android.simplenews.common

import android.content.Context
import android.content.pm.PackageManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

fun interface InstalledApps {
  /**
   * Returns true if [packageName] is installed. Android hides other apps by default, so the
   * manifest's `<queries>` has to name the package, or this always returns false.
   */
  fun has(packageName: String): Boolean
}

class PackageManagerApps @Inject constructor(@ApplicationContext private val context: Context) : InstalledApps {
  override fun has(packageName: String): Boolean =
    try {
      context.packageManager.getPackageInfo(packageName, 0)
      true
    } catch (_: PackageManager.NameNotFoundException) {
      false
    }
}