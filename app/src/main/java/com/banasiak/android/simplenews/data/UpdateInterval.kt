package com.banasiak.android.simplenews.data

import java.time.Duration

enum class UpdateInterval(val duration: Duration?) {
  MANUAL(null),
  MINUTES_30(Duration.ofMinutes(30)),
  HOUR_1(Duration.ofHours(1)),
  HOURS_4(Duration.ofHours(4)),
  HOURS_8(Duration.ofHours(8)),
  HOURS_16(Duration.ofHours(16)),
  HOURS_24(Duration.ofHours(24))
}