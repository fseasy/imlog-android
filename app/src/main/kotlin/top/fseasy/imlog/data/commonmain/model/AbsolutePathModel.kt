package top.fseasy.imlog.data.commonmain.model

import top.fseasy.imlog.domain.model.AppPath
import top.fseasy.imlog.domain.model.UriStr

/**
 * should be used for UI/Data layer.
 *
 * @see top.fseasy.imlog.data.mapper AbsolutePathModelMapper.kt
 * @StoragePathModel can be transformed to this type, with platform specific context.
 */
sealed interface AbsolutePathModel {
  data class UriStrModel(val value: UriStr) : AbsolutePathModel

  data class AppPathModel(val value: AppPath) : AbsolutePathModel
}