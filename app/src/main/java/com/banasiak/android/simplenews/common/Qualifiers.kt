package com.banasiak.android.simplenews.common

import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

/** A scope that lives as long as the process, for work that outlasts the screen that starts it. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope