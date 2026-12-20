package com.banasiak.android.simplenews.data

import java.time.Duration

enum class UpdateInterval(val duration: Duration?) {
  MANUAL(null),
  HOUR_1(Duration.ofHours(1)),
  HOURS_4(Duration.ofHours(4)),
  HOURS_12(Duration.ofHours(12)),
  HOURS_24(Duration.ofHours(24))
}