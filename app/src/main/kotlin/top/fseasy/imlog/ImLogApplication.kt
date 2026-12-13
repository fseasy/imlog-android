package top.fseasy.imlog

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import timber.log.Timber
import top.fseasy.imlog.common.initKermitLogger
import top.fseasy.imlog.data.util.CrashReportingTree

@HiltAndroidApp
class ImLogApplication : Application(), Configuration.Provider, SingletonImageLoader.Factory {
  // For HiltWorker
  @Inject lateinit var workerFactory: HiltWorkerFactory
  // For hilt ImageLoader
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
  }

  /** 通过实现 SingletonImageLoader.Factory， 让全局单例 ImageLoader 和 Hilt 里绑定的一致，这样都可以解析我们自定义的路径 fetcher */
  override fun newImageLoader(context: PlatformContext): ImageLoader = imageLoader.get()
}
