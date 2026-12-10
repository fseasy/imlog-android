package top.fseasy.imlog.domain.model.message

sealed interface MessageType {
  val value: String

  /** 仅包含有附件的消息类型，用于在编译期排除 Text */
  sealed interface Attachment : MessageType {
    companion object {
      val entries: List<Attachment> by lazy {
        listOf(Image, Video, Audio, Voice, GenericFile)
      }

      private val valueMap: Map<String, Attachment> by lazy {
        entries.associateBy(Attachment::value)
      }

      fun fromValueOrNull(value: String): Attachment? = valueMap[value]
    }
  }

  sealed interface WithDimension : Attachment {
    companion object {
      val entries: List<WithDimension> by lazy { listOf(Image, Video) }
    }
  }

  sealed interface Playable : Attachment {
    companion object {
      val entries: List<Playable> by lazy { listOf(Video, Audio, Voice) }
    }
  }

  data object Text : MessageType {
    override val value: String = "text"
  }

  data object Image : WithDimension {
    override val value: String = "image"
  }

  data object Video : WithDimension, Playable {
    override val value: String = "video"
  }

  data object Audio : Playable {
    override val value: String = "audio"
  }

  data object Voice : Playable {
    override val value: String = "voice"
  }

  data object GenericFile : Attachment {
    override val value: String = "generic_file"
  }

  companion object {
    val defaultType: MessageType = Text

    // 用 by lazy 规避初始化顺序坑：在 companion object 里引用嵌套 data object 时，用 by lazy
    // 可以彻底避免类加载顺序导致的空指针问题。
    val entries: List<MessageType> by lazy {
      listOf(Text) + Attachment.entries
    }

    private val valueMap: Map<String, MessageType> by lazy {
      entries.associateBy(MessageType::value)
    }

    fun fromValueOrNull(value: String): MessageType? = valueMap[value]
  }
}
