package top.fseasy.imlog.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import top.fseasy.imlog.data.commonmain.database.SqlDelightRunner
import top.fseasy.imlog.data.database.createSqlDelightDb
import top.fseasy.imlog.domain.repository.DbRunner
import top.fseasy.imlog.sqldelight.SqlDelightDb

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

  @Provides
  @Singleton
  fun provideSqlDelightDb(@ApplicationContext context: Context): SqlDelightDb {
    return createSqlDelightDb(context)
  }

  /** Provides for data layer (commonMain) */
  @Provides
  @Singleton
  fun provideSqlDelightRunner(
      database: SqlDelightDb,
      @GeneralIoDispatcher generalIoDispatcher: CoroutineDispatcher,
      @DbWriteDispatcher dbWriteDispatcher: CoroutineDispatcher,
  ): SqlDelightRunner {
    return SqlDelightRunner(database, generalIoDispatcher, dbWriteDispatcher = dbWriteDispatcher)
  }

  /** Provides for domain */
  @Provides @Singleton fun provideDbRunner(impl: SqlDelightRunner): DbRunner = impl
}
