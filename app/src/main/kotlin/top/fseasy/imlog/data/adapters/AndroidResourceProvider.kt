package top.fseasy.imlog.data.adapters

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import top.fseasy.imlog.R
import top.fseasy.imlog.data.constants.APP_STATIC_NAME
import top.fseasy.imlog.domain.port.ResourceProvider
import top.fseasy.imlog.domain.port.StringArrayResId
import top.fseasy.imlog.domain.port.StringConstantId
import top.fseasy.imlog.domain.port.StringResId

/** Platform independent. */
@Singleton
class AndroidResourceProvider
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : ResourceProvider {
  override fun getStringArray(id: StringArrayResId): Array<String> {
    return context.resources.getStringArray(
        when (id) {
          StringArrayResId.RandomUsernameAdjectives -> R.array.random_username_adjectives
          StringArrayResId.RandomUsernameNouns -> R.array.random_username_nouns
        },
    )
  }

  override fun getString(id: StringResId): String {
    return context.resources.getString(
        when (id) {
          StringResId.AppName -> R.string.app_name
          StringResId.TopicInitialName -> R.string.topic_initial_name
          StringResId.TopicInitialDescription -> R.string.topic_initial_description
          StringResId.DefaultImageFilename -> R.string.term_default_image_filename
          StringResId.DefaultVideoFilename -> R.string.term_default_video_filename
          StringResId.DefaultAudioFilename -> R.string.term_default_audio_filename
          StringResId.DefaultGenericFilename -> R.string.term_default_generic_filename
        },
    )
  }

  override fun getConstString(id: StringConstantId): String {
    return when (id) {
      StringConstantId.AppStaticName -> APP_STATIC_NAME
    }
  }
}
