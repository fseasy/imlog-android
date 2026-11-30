package top.fseasy.imlog.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import javax.inject.Inject
import top.fseasy.imlog.data.commonmain.util.defaultJson
import top.fseasy.imlog.domain.repository.BackgroundTaskRunner
import top.fseasy.imlog.domain.usecase.composer.sendattachment.FinishSendAttachmentMessagePayload

class BackgroundTaskRunnerImpl
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : BackgroundTaskRunner {

  override suspend fun finishSendAttachmentMessage(payload: FinishSendAttachmentMessagePayload) {
    val serializedPayload =
        defaultJson.encodeToString(
            FinishSendAttachmentMessagePayloadDto.serializer(),
            payload.toDto(),
        )
    val workerRequest =
        OneTimeWorkRequestBuilder<FinishSendAttachmentMessageWorker>()
            .setInputData(workDataOf(KEY_INPUT_PAYLOAD to serializedPayload))
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                Duration.ofMinutes(1),
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) // Expedited work
            .build()
    WorkManager.getInstance(context).enqueue(workerRequest)
  }
}
