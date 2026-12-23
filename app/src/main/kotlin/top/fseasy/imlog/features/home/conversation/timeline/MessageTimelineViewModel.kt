package top.fseasy.imlog.features.home.conversation.timeline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.insertSeparators
import androidx.paging.map
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.TimeZone
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.ui.commonmain.util.toLocaleEpochDays
import kotlin.time.Duration.Companion.minutes

@HiltViewModel(assistedFactory = MessageTimelineViewModel.Factory::class)
class MessageTimelineViewModel
@AssistedInject
constructor(
    @Assisted("userId") userIdRaw: String,
    @Assisted("topicId") topicIdRaw: String,
    messageRepository: MessageRepository,
) : ViewModel() {

  @AssistedFactory
  interface Factory {
    fun create(
        @Assisted("userId") userIdRaw: String,
        @Assisted("topicId") topicIdRaw: String,
    ): MessageTimelineViewModel
  }

  val userId: UserId = UserId(userIdRaw)
  val topicId: TopicId = TopicId(topicIdRaw)

  // Item is sorted in DESC order => in Timeline LazyColumn view, rendered with reverseLayout =
  // true.
  val pagedMessagesStateFlow: Flow<PagingData<TimelineItemUiModel>> =
      messageRepository
          .pagedTopicMessages(topicId)
          .map { pagingTimelineMessage ->
            pagingTimelineMessage.map { timelineMessage ->
              val messageUiModel = timelineMessage.toUiModel(signInUserId = userId)
              TimelineItemUiModel.MessageItem(messageUiModel)
            }
          }
          .map { pagingMessageUiModel ->
            pagingMessageUiModel.insertSeparators { newer, older ->
              pagingDataInsertSeparators(
                  newerMessageItem = newer,
                  olderMessageItem = older,
                  timeZone = TimeZone.currentSystemDefault(),
              )
            }
          }
          .cachedIn(viewModelScope)
}

/**
 * @param newerMessageItem the before item of this paging. if it's null, means the
 *   [olderMessageItem] is the first item of this paging
 * @param olderMessageItem the after item of this paging. if it's null, means the [newerMessageItem]
 *   is the last item of this paging
 *
 * NOTE1: demonstrate the logic:
 *
 * - paging data: 1, 2, 3
 * - insertSeparator each inputs:
 *     - before = null, after = 1 => null, 1
 *     - before = 1, after = 2 => 1, <date-sep if same-day>, 2
 *     - before = 2, after = 3 => 2, <date-sep if same-day>, 3
 *     - before = 3, after = null => 3, <date-sep>, null
 *
 * NOTE 2: as the doc:
 *
 * > Separators are recomputed as new pages are loaded. Separators placed at terminal boundaries
 * > (where before or after is null) are temporary and will be re-evaluated when adjacent pages
 * > load.
 *
 * So don't worry about any weird separator occurs after new paging data loaded
 */
private fun pagingDataInsertSeparators(
    newerMessageItem: TimelineItemUiModel?,
    olderMessageItem: TimelineItemUiModel?,
    timeZone: TimeZone,
): TimelineItemUiModel? {
  val newerMessage = (newerMessageItem as? TimelineItemUiModel.MessageItem)?.message ?: return null
  val olderMessage =
      (olderMessageItem as? TimelineItemUiModel.MessageItem)?.message
          ?: return TimelineItemUiModel.TimeGroupHeader(
              anchorMessageId = newerMessage.id,
              timestampMs = newerMessage.createdAt.toEpochMilliseconds(),
              showDate = true,
          )

  val newerMessageDay = newerMessage.createdAt.toLocaleEpochDays(timeZone)
  val olderMessageDay = olderMessage.createdAt.toLocaleEpochDays(timeZone)
  if (newerMessageDay != olderMessageDay) {
    return TimelineItemUiModel.TimeGroupHeader(
        anchorMessageId = newerMessage.id,
        timestampMs = newerMessage.createdAt.toEpochMilliseconds(),
        showDate = true,
    )
  }

  if ((newerMessage.createdAt - olderMessage.createdAt) >= TIME_GROUP_INTERVAL) {
    return TimelineItemUiModel.TimeGroupHeader(
        anchorMessageId = newerMessage.id,
        timestampMs = newerMessage.createdAt.toEpochMilliseconds(),
        showDate = false,
    )
  }

  return null
}

private val TIME_GROUP_INTERVAL = 5.minutes
