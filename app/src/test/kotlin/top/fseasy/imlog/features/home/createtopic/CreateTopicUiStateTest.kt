package top.fseasy.imlog.features.home.createtopic

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.TopicPresetAvatar
import top.fseasy.imlog.ui.model.TaskExecuteState

class CreateTopicUiStateTest {
  @Test
  fun creationLocksFormUntilNavigationOrFailure() {
    val form = CreateTopicUiState(avatar = AvatarModel.Preset(TopicPresetAvatar.Leaf))
    assertFalse(form.isCreatingTopic)
    assertTrue(form.copy(createTopicState = TaskExecuteState.Executing).isCreatingTopic)
    assertTrue(form.copy(createTopicState = TaskExecuteState.Success(TopicId.random())).isCreatingTopic)
    assertFalse(form.copy(createTopicState = TaskExecuteState.Failure("failed")).isCreatingTopic)
  }
}
