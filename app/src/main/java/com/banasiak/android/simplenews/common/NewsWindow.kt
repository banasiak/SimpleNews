package com.banasiak.android.simplenews.common

import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/** Returns the moment yesterday began in the clock's time zone. Older articles aren't shown. */
fun Clock.startOfYesterday(): Instant = LocalDate.now(this).minusDays(1).atStartOfDay(zone).toInstant()