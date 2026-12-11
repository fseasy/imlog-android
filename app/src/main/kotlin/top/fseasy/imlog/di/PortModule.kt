package top.fseasy.imlog.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import top.fseasy.imlog.data.adapters.AndroidLocalizedDateFormatter
import top.fseasy.imlog.data.adapters.AndroidResourceProvider
import top.fseasy.imlog.domain.port.LocalizedTimeFormatter
import top.fseasy.imlog.domain.port.ResourceProvider

@Module
@InstallIn(SingletonComponent::class)
abstract class PortModule {
  @Binds
  abstract fun bindResourceProvider(
      resourceProviderImpl: AndroidResourceProvider,
  ): ResourceProvider

  @Binds
  abstract fun bindLocalizedTimeFormatter(
      impl: AndroidLocalizedDateFormatter,
  ): LocalizedTimeFormatter
}
