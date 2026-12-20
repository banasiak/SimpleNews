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