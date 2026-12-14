package top.fseasy.imlog.features.home.createtopic

import android.content.res.Resources
import com.attafitamim.krop.core.crop.CropError
import top.fseasy.imlog.R

fun CreateTopicError.toMessage(resources: Resources): String =
    when (this) {
      CreateTopicError.CopyAvatarFailed ->
          resources.getString(R.string.create_topic_err_text_failed_due_to_copy_avatar_error)
      CreateTopicError.CreateTopicDbFailed ->
          resources.getString(R.string.create_topic_err_text_failed_due_to_db_error)
      CreateTopicError.StageAvatarFailed ->
          resources.getString(R.string.error_unknown) // 可按需替换为专用临时文件保存失败文案
      CreateTopicError.EncodeAvatarFailed ->
          resources.getString(R.string.error_unknown) // 可按需替换为专用图片编码失败文案
      is CreateTopicError.CropAvatarFailed -> error.toMessage(resources)
      CreateTopicError.UnexpectedFailure -> resources.getString(R.string.error_unknown)
    }

fun CropError.toMessage(resources: Resources): String =
    when (this) {
      CropError.LoadingError -> resources.getString(R.string.error_unknown) // TODO: 替换为图片加载失败文案
      CropError.SavingError -> resources.getString(R.string.error_unknown) // TODO: 替换为图片裁剪保存失败文案
    }
