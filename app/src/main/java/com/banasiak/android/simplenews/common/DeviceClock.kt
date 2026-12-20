package com.banasiak.android.simplenews.common

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** A clock that follows the phone's time zone, which [Clock.systemDefaultZone] reads only once. */
object DeviceClock : Clock() {
  override fun getZone(): ZoneId = ZoneId.systemDefault()

  override fun withZone(zone: ZoneId): Clock = system(zone)

  override fun instant(): Instant = Instant.now()
}