package com.banasiak.android.simplenews.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.banasiak.android.simplenews.data.FeedRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class RefreshWorker @AssistedInject constructor(
  @Assisted context: Context,
  @Assisted parameters: WorkerParameters,
  private val repository: FeedRepository
) : CoroutineWorker(context, parameters) {
  override suspend fun doWork(): Result {
    if (!repository.refresh()) return if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.success()
    repository.refreshLogos()
    return Result.success()
  }

  private companion object {
    const val MAX_RETRIES = 3
  }
}