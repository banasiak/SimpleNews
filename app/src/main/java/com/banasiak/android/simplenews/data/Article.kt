package com.banasiak.android.simplenews.data

import android.os.Parcelable
import androidx.room3.Entity
import androidx.room3.Index
import kotlinx.parcelize.Parcelize

@Entity(tableName = "articles", primaryKeys = ["feedId", "guid"], indices = [Index("publishedAt")])
data class Article(
  val feedId: Long,
  val guid: String,
  val title: String,
  val summary: String?,
  val link: String,
  val imageUrl: String?,
  val publishedAt: Long,
  // the feed gave no usable date, so publishedAt is when the app first saw the article
  val dateGuessed: Boolean = false,
  val read: Boolean = false
)

@Parcelize
data class ArticleId(val feedId: Long, val guid: String) : Parcelable

val Article.id: ArticleId get() = ArticleId(feedId, guid)

/** The guid the app gives an article when the feed's own is missing, or belongs to another article. */
fun Article.madeGuid(): String = "$link $title"

// RssFeedParser uses the link alone when that's enough to tell the articles apart
fun Article.hasMadeGuid(): Boolean = guid == link || guid == madeGuid()