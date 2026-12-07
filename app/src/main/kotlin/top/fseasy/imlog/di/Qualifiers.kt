package top.fseasy.imlog.di

import javax.inject.Qualifier

// === Scope ===
@Retention(AnnotationRetention.RUNTIME) @Qualifier annotation class ApplicationDefaultScope

@Retention(AnnotationRetention.RUNTIME) @Qualifier annotation class ApplicationIoScope

// === Dispatchers ===
/** It will be limited to parallelism = 1 */
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class DbWriteDispatcher

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class GeneralIoDispatcher
