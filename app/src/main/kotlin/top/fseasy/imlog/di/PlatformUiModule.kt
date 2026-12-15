package top.fseasy.imlog.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityComponent
import dagger.hilt.android.scopes.ActivityScoped
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import top.fseasy.imlog.ui.commonmain.ExternalFileActions
import top.fseasy.imlog.ui.commonmain.util.ImTimeFormatter
import top.fseasy.imlog.ui.util.AndroidExternalFileActions
import top.fseasy.imlog.ui.util.AndroidImTimeFormatter

/** 如果它只在 UI 层（Activity / Compose）里被调用，继续放在 @ActivityScoped 比 @Singleton 更合适。 */
@Module
@InstallIn(ActivityComponent::class)
abstract class PlatformUiActivityBindsModule {
  @Binds
  @ActivityScoped
  abstract fun bindExternalFileActions(
      impl: AndroidExternalFileActions,
  ): ExternalFileActions
}

/** 纯数据计算 + 全局缓存 + 系统监听器，适合 @Singleton。 */
@Module
@InstallIn(SingletonComponent::class)
abstract class PlatformUiSingletonBindsModule {
  /** 有系统监视器 ContentObserver，用 SingletonComponent+Singleton 防止 ContentObserver 泄漏和重复注册 */
  @Binds
  @Singleton
  abstract fun bindTimeFormatter(
      impl: AndroidImTimeFormatter,
  ): ImTimeFormatter
}
