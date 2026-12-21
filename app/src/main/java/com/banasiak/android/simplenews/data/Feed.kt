package com.banasiak.android.simplenews.data

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(tableName = "feeds", indices = [Index(value = ["url"], unique = true)])
data class Feed(
  // never reused, so an article saved late can't turn up under a newer feed
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val url: String,
  val title: String,
  val siteUrl: String? = null,
  val folder: String? = null
)

/** The order folders are listed in everywhere, with "no folder" last. */
val FOLDER_ORDER: Comparator<String?> = nullsLast(String.CASE_INSENSITIVE_ORDER)

/** Returns the names of the folders these feeds are in, in [FOLDER_ORDER]. */
fun List<Feed>.folders(): List<String> = mapNotNull { it.folder }.distinct().sortedWith(FOLDER_ORDER)

/**
 * Returns the folder to put a feed in when the user names [name]: one of [existing] whose name
 * differs only in case, or else [name] trimmed. Returns null for a blank name.
 */
fun matchFolder(name: String?, existing: Collection<String>): String? {
  val trimmed = name?.trim()?.ifEmpty { null } ?: return null
  return existing.find { it == trimmed } ?: existing.find { it.equals(trimmed, ignoreCase = true) } ?: trimmed
}

/** Returns the title for a feed called [name], which is its address when it has no name. */
fun feedTitle(name: String, url: String): String = name.ifEmpty { url }

/** True if the feed has only its address for a title, so its real name should replace it. */
val Feed.isNameless: Boolean get() = title == url