package top.fseasy.imlog.data.player

import androidx.media3.common.Player
import top.fseasy.imlog.domain.player.VideoSurfaceSource

class AndroidVideoSurfaceSource(
    // 用 Lambda 延迟获取
    val playerProvider: () -> Player,
) : VideoSurfaceSource
