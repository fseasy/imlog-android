package top.fseasy.imlog.domain.model.message

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import top.fseasy.imlog.domain.model.UriStr

@JvmInline
@Serializable
value class MessageId(val value: String) {
  init {
    require(value.startsWith(PREFIX)) { "Invalid MessageId prefix" }
  }

  // NOTE!
  // UUID V7 is time-order awareness, so you can use it to order, or as a SEQUENCE signal
  companion object {
    private const val PREFIX = "msg_"

    @OptIn(ExperimentalUuidApi::class)
    fun random(): MessageId {
      val uuid = Uuid.generateV7().toHexString()
      return MessageId("${PREFIX}${uuid}")
    }
  }
}

sealed interface CacheAttachmentSource {

  data class Cache(val filename: String) : CacheAttachmentSource

  data class StorageUri(val filename: String) : CacheAttachmentSource

  /** shouldn't exist but in case */
  data object IllegalState : CacheAttachmentSource
}

sealed interface UriAttachmentSource {
  data class SourceTemporary(val uriStr: UriStr) : UriAttachmentSource

  data class Storage(val filename: String) : UriAttachmentSource

  /** We don't want to raise error, just set it to illegal */
  data object IllegalState : UriAttachmentSource
}

