package top.fseasy.imlog.data.media.player

import androidx.media3.common.Player
import top.fseasy.imlog.domain.media.player.VideoSurfaceSource

class AndroidVideoSurfaceSource(
    // 用 Lambda 延迟获取
    val playerProvider: () -> Player,
) : VideoSurfaceSource
