package top.fseasy.imlog.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

@Module
@InstallIn(SingletonComponent::class)
object DispatcherModule { // 无状态 @Provides 方法用 object，性能更好

  @Provides
  @GeneralIoDispatcher
  fun provideGeneralIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

  @Provides
  @Singleton // 必须全局唯一，所有写事务才会排队到同一个单线程视图
  @DbWriteDispatcher
  fun provideDbWriteDispatcher(): CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
}
