package top.fseasy.imlog.domain.model

data class UserInitData(
    val userId: UserId,
    val firstTopicCreated: Boolean,
    val needsDataMigration: Boolean,
    val welcomeShown: Boolean,
)
