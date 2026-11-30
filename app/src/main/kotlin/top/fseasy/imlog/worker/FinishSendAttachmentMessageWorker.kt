package top.fseasy.imlog.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import timber.log.Timber
import top.fseasy.imlog.data.commonmain.util.defaultJson
import top.fseasy.imlog.domain.usecase.composer.sendattachment.FinishSendAttachmentMessagePayload
import top.fseasy.imlog.domain.usecase.composer.sendattachment.SendAttachmentUseCaseFactory

@HiltWorker
class FinishSendAttachmentMessageWorker
@AssistedInject
constructor(
    @Assisted context: Context,
    @Assisted workerParams: WorkerParameters,
    private val sendUseCaseFactory: SendAttachmentUseCaseFactory,
) : CoroutineWorker(appContext = context, workerParams) {

  suspend fun executeUseCase(payload: FinishSendAttachmentMessagePayload) {
    sendUseCaseFactory.get(payload.messageType).runBackground(payload)
  }

  override suspend fun doWork(): Result {
    val serializedPayload =
        inputData.getString(KEY_INPUT_PAYLOAD)
            ?: return failureWithLog("InputData: no payload found")
    val payload =
        try {
          defaultJson
              .decodeFromString(
                  FinishSendAttachmentMessagePayloadDto.serializer(),
                  serializedPayload,
              )
              .toDomain()
        } catch (e: Exception) {
          return failureWithLog(
              "Failed to deserialize payload: $serializedPayload",
              throwable = e,
          )
        }
    val maxRetries = DEFAULT_MAX_RETRIES
    return try {
      executeUseCase(payload)
      Result.success()
    } catch (e: Exception) {
      // runAttemptCount is WorkManager's internal counter
      return if (runAttemptCount >= maxRetries) {
        failureWithLog(e.message ?: "$e")
      } else {
        Timber.w(e, "retry $runAttemptCount/$maxRetries")
        Result.retry()
      }
    }
  }
}
