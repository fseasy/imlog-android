package top.fseasy.imlog

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import timber.log.Timber
import top.fseasy.imlog.common.initKermitLogger
import top.fseasy.imlog.data.util.CrashReportingTree

@HiltAndroidApp
class ImLogApplication : Application(), Configuration.Provider {
  // For HiltWorker
  @Inject lateinit var workerFactory: HiltWorkerFactory
  @Inject lateinit var imageLoader: dagger.Lazy<ImageLoader>

  override val workManagerConfiguration: Configuration
    get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

  override fun onCreate() {
    super.onCreate()
    // TODO: remove Timber when KMP migration.
    if (BuildConfig.DEBUG) {
      Timber.plant(Timber.DebugTree())
    } else {
      Timber.plant(CrashReportingTree())
    }
    initKermitLogger(BuildConfig.DEBUG)
    // 将 hilt 构建的单例同步给 coil singleton
    SingletonImageLoader.setSafe { imageLoader.get() }
  }
}
