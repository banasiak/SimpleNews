package com.banasiak.android.simplenews.feed

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

// many feeds get the weekday wrong, so it's ignored
private const val WEEKDAY = "^(?:[A-Za-z]+,? )?"
private const val CLOCK = "(\\d{1,2}:\\d{2}(?::\\d{2}(?:\\.\\d{1,9})?)?)(?: ?([AaPp][Mm])\\b)?"
private const val ZONE = "([A-Za-z]+|(?:GMT|UTC)?[+-]\\d{1,2}(?::?\\d{2})?)"
private const val TIME = "(?:[Tt ]$CLOCK ?$ZONE?)?$"
private val YEAR_FIRST = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$TIME")
private val DAY_FIRST = Regex("$WEEKDAY(\\d{1,2})[ -]([A-Za-z]{3,9})[ -](\\d{4}|\\d{2})$TIME")
private val MONTH_FIRST = Regex("$WEEKDAY([A-Za-z]{3,9}) (\\d{1,2}),? (\\d{4})$TIME")

// the order Java and Unix print a date in, with the year last
private val YEAR_LAST = Regex("$WEEKDAY([A-Za-z]{3,9}) (\\d{1,2}) $CLOCK(?: $ZONE)? (\\d{4})$")

private val OFFSET = Regex("^(?:GMT|UTC)?([+-])(\\d{1,2})(?::?(\\d{2}))?$", RegexOption.IGNORE_CASE)
private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

// the zone names RFC 822 defines, and common ones elsewhere. Any other name counts as UTC: being
// hours off is better than taking an old article for a new one
private val ZONES =
  mapOf(
    "EST" to "-5",
    "EDT" to "-4",
    "CST" to "-6",
    "CDT" to "-5",
    "MST" to "-7",
    "MDT" to "-6",
    "PST" to "-8",
    "PDT" to "-7",
    "AKST" to "-9",
    "AKDT" to "-8",
    "HST" to "-10",
    "BST" to "+1",
    "WEST" to "+1",
    "CET" to "+1",
    "CEST" to "+2",
    "EET" to "+2",
    "EEST" to "+3",
    "MSK" to "+3",
    "IST" to "+5:30",
    "HKT" to "+8",
    "SGT" to "+8",
    "AWST" to "+8",
    "JST" to "+9",
    "KST" to "+9",
    "ACST" to "+9:30",
    "ACDT" to "+10:30",
    "AEST" to "+10",
    "AEDT" to "+11",
    "NZST" to "+12",
    "NZDT" to "+13"
  )

/**
 * Reads the date formats feeds use: RFC 822 and its variants for RSS, ISO 8601 for Atom, and the
 * order Java and Unix print a date in. A note in parentheses at the end, such as "(UTC)", is
 * ignored. A date without a zone counts as UTC. Returns null for anything else.
 */
fun parseFeedDate(text: String?): Instant? {
  val trimmed = text?.replace(SPACES, " ")?.trim().orEmpty().withoutNote()
  return try {
    YEAR_FIRST.find(trimmed)?.destructured?.let { (year, month, day, time, half, zone) ->
      instant(year, month.toInt(), day, time(time, half), zone)
    }
      ?: DAY_FIRST.find(trimmed)?.destructured?.let { (day, month, year, time, half, zone) ->
        instant(year, month(month), day, time(time, half), zone)
      }
      ?: MONTH_FIRST.find(trimmed)?.destructured?.let { (month, day, year, time, half, zone) ->
        instant(year, month(month), day, time(time, half), zone)
      }
      ?: YEAR_LAST.find(trimmed)?.destructured?.let { (month, day, time, half, zone, year) ->
        instant(year, month(month), day, time(time, half), zone)
      }
  } catch (_: DateTimeException) {
    null
  }
}

// a string search rather than a regular expression, which a hostile string full of "(" could make
// slow
private fun String.withoutNote(): String = if (endsWith(')') && contains('(')) substringBeforeLast('(').trimEnd() else this

// 0 isn't a month, so an unknown name fails like any other wrong date
private fun month(name: String): Int = MONTHS.indexOf(name.take(3).lowercase()) + 1

// noon keeps a bare date on the same day in nearly every time zone
private fun time(text: String, half: String): LocalTime {
  if (text.isEmpty()) return LocalTime.NOON
  val time = LocalTime.parse(if (text.indexOf(':') == 1) "0$text" else text)
  return if (half.isEmpty()) time else time.withHour(time.hour % 12 + if (half.equals("PM", ignoreCase = true)) 12 else 0)
}

private fun instant(year: String, month: Int, day: String, time: LocalTime, zone: String): Instant =
  LocalDate.of(if (year.length == 2) 2000 + year.toInt() else year.toInt(), month, day.toInt()).atTime(time).toInstant(offset(zone))

private fun offset(zone: String): ZoneOffset {
  val (sign, hours, minutes) = OFFSET.find(ZONES[zone.uppercase()] ?: zone)?.destructured ?: return ZoneOffset.UTC
  val total = hours.toInt() * 60 + (minutes.toIntOrNull() ?: 0)
  return ZoneOffset.ofTotalSeconds((if (sign == "-") -total else total) * 60)
}