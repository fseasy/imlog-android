package top.fseasy.imlog.data.commonmain.media.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.AppUniformPathModel
import top.fseasy.imlog.domain.model.InternalStorageRootSource
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.message.AttachmentFile
import top.fseasy.imlog.domain.model.message.AttachmentPathSnapshot
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.port.player.MediaPlaybackState
import top.fseasy.imlog.domain.port.player.MediaPlaybackTarget
import top.fseasy.imlog.domain.port.player.PlayerStatus
import top.fseasy.imlog.domain.port.player.VideoSurfaceSource
import top.fseasy.imlog.domain.port.storage.AcquiredAttachmentMeta
import top.fseasy.imlog.domain.port.storage.AppUniformPathUriResolver
import top.fseasy.imlog.domain.port.storage.LeasedAttachmentFileResolver
import top.fseasy.imlog.domain.port.storage.MessageAttachmentFileResolver
import top.fseasy.imlog.domain.repository.AttachmentPlaybackMeta

class MediaPlaybackControllerTest {
  private val a = MediaPlaybackTarget.fromMessageId(MessageId("msg_a"))
  private val b = MediaPlaybackTarget.fromMessageId(MessageId("msg_b"))

  @Test fun selectingBReleasesAImmediatelyAndBackgroundCancelsB() = scenario {
    controller.play(a)
    val gate = delayNextUri()
    controller.togglePlayPause(b)
    assertEquals(1, leases)
    assertEquals(b.playbackId, controller.playbackState.value.playingId)
    assertEquals(PlayerStatus.Loading, controller.playbackState.value.status)
    controller.pauseAll()
    gate.complete(Unit)
    assertNull(controller.playbackState.value.playingId)
    assertEquals(1, player.loads)
    assertEquals(0, leases)
  }

  @Test fun selectingAAgainReplacesPendingB() = scenario {
    controller.play(a)
    val gate = delayNextUri()
    controller.togglePlayPause(b)
    controller.togglePlayPause(a)
    controller.stopIfActive(b)
    gate.complete(Unit)
    assertTrue(controller.playbackState.value.hasPlayIntent(a.playbackId))
    assertEquals(2, player.loads)
    assertEquals(1, leases)
  }

  @Test fun closingAndReopeningVideoIgnoresOldLoad() = scenario {
    val gate = delayNextUri()
    controller.play(b)
    controller.pauseIfActive(b)
    controller.play(b)
    gate.complete(Unit)
    assertEquals(1, player.loads)
    assertTrue(controller.playbackState.value.hasPlayIntent(b.playbackId))
    controller.pauseIfActive(b)
    assertEquals(b.playbackId, controller.playbackState.value.playingId)
    assertFalse(controller.playbackState.value.wantsPlayback)
  }

  @Test fun inactiveMessageAndDraftCannotSeekOrInterruptPlayback() = scenario {
    controller.play(a)
    val draft = MediaPlaybackTarget.LocalFile("draft", path, 10.seconds, null)
    controller.seekToRatio(b, 0.5f)
    controller.seekToRatio(draft, 0.5f)
    assertTrue(controller.playbackState.value.hasPlayIntent(a.playbackId))
    assertEquals(Duration.ZERO, player.playPositionState.value)
    controller.togglePlayPause(draft)
    controller.togglePlayPause(draft)
    controller.seekToRatio(draft, 0.5f)
    assertEquals(5.seconds, player.playPositionState.value)
    assertFalse(controller.playbackState.value.wantsPlayback)
    assertEquals(2, player.loads)
  }

  @Test fun seekNeverReloadsOrChangesIntent() = scenario {
    controller.play(a)
    controller.seekToRatio(a, 0.25f)
    assertEquals(30.seconds, player.playPositionState.value)
    assertTrue(controller.playbackState.value.wantsPlayback)
    controller.pauseAll()
    controller.seekToRatio(a, 0.5f)
    assertEquals(60.seconds, player.playPositionState.value)
    assertFalse(controller.playbackState.value.wantsPlayback)
    player.playbackState.value = player.playbackState.value.copy(totalDuration = null)
    controller.seekToRatio(a, 0.75f)
    assertEquals(60.seconds, player.playPositionState.value)
    assertEquals(1, player.loads)
    assertEquals(1, leases)
  }

  @Test fun failedSwitchNeverRestartsPreviousTrackAndCanRetry() = scenario {
    controller.play(a)
    failNextUri = true
    controller.play(b)
    assertEquals(0, leases)
    assertEquals(b.playbackId, controller.playbackState.value.playingId)
    assertEquals(PlayerStatus.Error, controller.playbackState.value.status)
    assertFalse(controller.playbackState.value.wantsPlayback)
    controller.togglePlayPause(b)
    assertTrue(controller.playbackState.value.hasPlayIntent(b.playbackId))
  }

  private fun scenario(block: Fixture.() -> Unit) {
    val fixture = Fixture()
    try {
      fixture.block()
    } finally {
      fixture.controller.close()
      assertEquals(0, fixture.leases)
    }
  }

  private class Fixture : LeasedAttachmentFileResolver, AppUniformPathUriResolver {
    val player = FakePlayer()
    val path = AppManagedPathModel.Internal(listOf("test"), InternalStorageRootSource.Cache)
    var leases = 0
    var failNextUri = false
    private var gate: CompletableDeferred<Unit>? = null
    fun delayNextUri() = CompletableDeferred<Unit>().also { gate = it }

    val controller = MediaPlaybackControllerImpl(
        this, this,
        MessageAttachmentFileResolver {
          AttachmentFile(AttachmentPathSnapshot(null, path, null), AttachmentPlaybackMeta(120.seconds, null))
        },
        PlayerStateHolderFactory { _, _ -> player },
        onResolveFileFailed = {},
        mainDispatcher = Dispatchers.Unconfined,
    )

    override suspend fun resolveExistingOrNull(path: AppUniformPathModel): UriStr? {
      val wait = gate
      gate = null
      wait?.await()
      if (!failNextUri) return UriStr("file:///test")
      failNextUri = false
      return null
    }

    private fun <T> lease(meta: T): AcquiredAttachmentMeta<T> {
      leases++
      return AcquiredAttachmentMeta(path, meta, isPersisted = false) { leases-- }
    }

    override suspend fun <Meta> acquireMessageAttachment(
        messageId: MessageId, fileResolver: MessageAttachmentFileResolver<Meta>,
    ) = fileResolver.resolve(messageId)?.let { lease(it.metadata) }

    override suspend fun <Meta> acquireLocalCache(path: AppManagedPathModel.Internal, metadata: Meta) =
        lease(metadata)
  }

  private class FakePlayer : PlayerStateHolder {
    override val playbackState = MutableStateFlow(MediaPlaybackState())
    override val playPositionState = MutableStateFlow(Duration.ZERO)
    override val videoSurfaceSource = object : VideoSurfaceSource {}
    var loads = 0
    override fun playNewTrack(input: PlayerMediaInput, initialPositionMs: Long) {
      loads++
      playbackState.value = MediaPlaybackState(
          input.id, PlayerStatus.Buffering, input.fileDuration, wantsPlayback = true,
      )
      playPositionState.value = initialPositionMs.milliseconds
    }
    override fun playCurrent() {
      playbackState.value = playbackState.value.copy(wantsPlayback = true)
    }
    override fun pauseCurrent() {
      playbackState.value = playbackState.value.copy(wantsPlayback = false)
    }
    override fun seekCurrentToRatio(ratio: Float) {
      playPositionState.value = checkNotNull(playbackState.value.totalDuration) * ratio.toDouble()
    }
    override fun changeSpeed(speed: Float) = Unit
    override fun reset(next: MediaPlaybackState) {
      playbackState.value = next
      playPositionState.value = Duration.ZERO
    }
    override fun close() = reset()
  }
}
