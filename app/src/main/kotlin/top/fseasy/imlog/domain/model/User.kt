package top.fseasy.imlog.domain.model

import kotlinx.serialization.Serializable
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

data class User(
    val id: UserId,
    val username: String,
    val avatarModel: UserAvatarModel,
    val lastSignInAt: kotlin.time.Instant,
    val createdAt: kotlin.time.Instant
)

@JvmInline
@Serializable
value class UserId(val value: String) {
  init {
    require(value.startsWith(PREFIX)) { "Invalid UserId prefix" }
  }

  companion object {
    private const val PREFIX = "usr_"

    @OptIn(ExperimentalUuidApi::class)
    fun random(): UserId {
      val uuid = Uuid.generateV7().toHexString()
      return UserId("${PREFIX}${uuid}")
    }
  }
}
