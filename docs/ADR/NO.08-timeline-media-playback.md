# ADR-08 时间线媒体播放、视频首帧与全屏转场

| 项目 | 内容 |
| --- | --- |
| 状态 | Accepted，待实现和真机验收 |
| 日期 | 2026-12-30 |
| 实施基线 | [feat/message-composer-opt @ 8c1b82d](https://github.com/fseasy/imlog-android/tree/8c1b82d5cfb85c490c73ea51a9533bb36a8964b3) · Conversation · Media3 1.11.1 |
| 关联 | [#14 后台播放](https://github.com/fseasy/imlog-android/issues/14) · [#51 视频预览](https://github.com/fseasy/imlog-android/issues/51) · [#59 误触与 Seek](https://github.com/fseasy/imlog-android/issues/59) |
| 前置决策 | [ADR-03 附件租约][lease] · [ADR-04 时间线][timeline] · [ADR-05 Caption 与 ASR][asr] |

**保留每个 Conversation 的单播放器和自研 OverlayLayout。播放限于前台，返回后保持暂停。视频用静态封面承接转场，Android 用 Media3 ContentFrame 等比显示和处理首帧。播放规则放在可迁移到 KMP 的现有控制器中。**

## 1. 背景与适用版本

用户在时间线切换语音、音频和视频时，需要知道哪条消息正在发声，能立即停止，并能在全屏看到比例正确的画面。后台出声、误触切歌和退出后仍播放会影响私人记录的使用。全屏闪黑和画面拉伸则让用户难以判断视频是否已打开。

### 1.1 Conversation 当前实现与改动范围

| 功能 | 8c1b82d 已有行为 | 本次处理 |
| --- | --- | --- |
| 全屏转场 | 图片和视频均已注册目标，`ConversationRoute` 在 `onDismissFinished` 才清空模型 | 保留时序，补齐视频封面与首帧交接 |
| 打开视频 | ShowVideo 创建 VideoShow，播放按钮调用 Toggle | 用户打开时显式播放一次，恢复界面时保持静音 |
| 视频方向 | `data/storage/metaresolver/VideoUtil` 已按 90°/270° 交换宽高 | 回归方向，旧数据按样本排查 |
| 列表波形与进度 | 列表已禁用波形交互，Holder 已同步 Seek 和位置跳变，控制器已读取续播缓存并取消旧加载 | 保留并回归，重点修正详情与全屏控制条的 Seek 行为 |
| 关闭视频 | 按钮已有 48dp 热区和 dismiss 回调，退出链路缺少停止视频的联动 | 确认退出时停止对应视频，真机验证是否另有点击丢失 |

本次为静态审查。黑屏持续时间、特定机型的合成问题和误触频率均未实测。下文勾选项代表待实施或待验证，不表示已修复。

## 2. 图片转场审查与复用边界

### 2.1 为什么保留 OverlayLayout

时间线需要保持列表和滚动位置。来源可能被裁切、回收或移出视口，目标可能处在缩放、平移和下拉的任意位置。退出时必须从用户眼前的矩形继续运动。项目已有一套处理这些条件的实现，见[项目技术说明](https://k.fseasy.top/p/jetpack-compose-image-fullscreen-viewer/)和 [OverlayLayout 源码][overlay]。没有证据表明 Compose SharedTransition API 普遍不适用。当前替换方案需要重新证明手势交接和列表回收场景，收益有限。

1. **来源**　`ImageMessageContent` 和 `VideoMessageContent` 共用 [MediaThumbnailContent][thumb]。列表按受限尺寸 Crop。Coil 使用 `toCoilThumbnailCacheKey(id)`，`recordThumbnailBounds` 用 `toOverlayItemKey(id)` 登记位置、圆角和媒体比例。图片缓存标识、几何标识和播放标识用途各异。
2. **入场**　`OverlaySceneState` 查询可见缩略图。命中时用 Geometry 在来源和全屏 Fit 矩形之间插值，同时处理裁切和圆角。未命中走 Fade。窗口变化重新计算 Fit 区域。场景在过渡阶段拦截触摸。
3. **内容**　[ImageFullScreenViewer][image] 用缩略图内存缓存作为占位，以独立的原图键加载全图并淡入。保留全屏 Fit，避免再次施加列表的比例限制。外层 DismissibleBox 和内层 ZoomableBox 通过 `overlayInteractiveTarget` 和变换交接链协调。放大时禁用下拉退出。
4. **退出**　单击图片、下拉确认或系统 Back 归入 `triggerDismiss`。Geometry 同步捕获当前视觉矩形并重置手势变换，再查最新来源。来源消失时现有实现收至屏幕中心，背景渐隐。它与入场缺来源时的 Fade 是两种路径。动画完成才清空模型。

**审查结论**　保留图片链路及其手势规则。视频已复用这套几何和手势逻辑，单击视频切换控件，单击图片关闭。视频需补上静态封面和播放器状态之间的交接。不要再叠加一套 sharedElement、独立退出动画或第二个 BackHandler。

需要验证两个边界。Coil 内存键不保证冷启动命中，必须能从缩略图来源重新加载。Geometry 的 Fit 矩形来自初始元数据，若旧数据与解码后显示比例不同，观察首帧是否跳变。以实际显示比例为准，仅在确认样本后修正数据或几何计算。

### 2.2 图片和视频的点击范围（#59）

[TimelineMessageItem][row] 把 `contextMenuClickable` 挂在填满宽度且包含内边距的整列上，缩略图本身不处理点击。这能解释为什么点到媒体以外也可能打开预览。长按菜单、引用、标签和 Thread 均与同一行共存。

决定将打开预览限定在实际缩略图矩形内，视频播放图标和时长角标都属于它。整行保留长按菜单。保持单一点击分发路径，避免父子各打开一次。手势由系统滑动阈值判定，滚动、取消、长按及已消费的子项点击均不得打开媒体。保留可访问的点击语义和长按操作。不要靠固定延迟消除误触。

## 3. 播放行为契约

| 事件 | 预期行为 |
| --- | --- |
| 时间线滚动或打开图片 | 当前语音、音频继续，列表项回收不销毁播放器 |
| 用户点开视频 | 立即停止此前音频，显示封面并发出一次明确的播放请求。加载失败保留封面和重试。关闭后不恢复此前音频 |
| 手动暂停、缓冲中取消播放 | 即使尚未出声，也清除播放意图。准备完成后保持暂停 |
| Home、切 App、锁屏、离开会话 | 取消待播请求，暂停当前媒体并记住位置。离开会话同时结束视频预览。返回前台不自动出声 |
| 配置变更、进程重建 | 同一存活会话的纯配置变更保留意图与进度。进程恢复、恢复序列化的 VideoShow 只恢复界面，等待用户播放 |
| Close、Back、下拉确认、视频被替换 | 退出一经确认就取消对应请求、停止对应视频。下拉回弹不停止。重复退出无副作用 |
| 用户 Seek | 只改变当前目标的位置。播放中继续，暂停及结束后保持静音。未激活或时长无效时不执行 |
| 播放结束、失败 | 显示重播或重试。明确重播从头开始。失败不无限加载，不自动重试 |
| 会话销毁 | 取消任务，关闭播放器并归还附件租约 |

前台播放覆盖短语音和长附件。保留音频焦点、耳机拔出处理及全局倍速。若以后要求锁屏持续收听，再单独决策 MediaSessionService、通知和系统控制。当前不引入后台服务、第二个播放器或持久化进度表。

## 4. 实施设计

### 4.1 KMP 边界

沿用现有目录与依赖方向，暂不移动 Gradle 模块。将 Android 依赖限制在现有平台实现中。

| 位置 | 职责与约束 |
| --- | --- |
| `domain/port/player` | 扩展已有 MediaPlaybackController、MediaPlaybackTarget、状态与 VideoSurfaceSource。公共契约只用稳定标识、Duration、值类型和 Flow |
| [MediaPlaybackControllerImpl][controller] | 在 `data/commonmain` 串行处理播放意图、目标、取消、文件租约和断点。通过现有 Holder 工厂接入平台。用假实现做确定性测试 |
| ConversationRoute / ViewModel / MediaPlaybackUiBridge | 将页面可见性、用户打开、确认退出映射为业务事件。页面持有 Overlay 模型，控制器持有播放状态。列表、详情和全屏共用同一状态 |
| [ExoPlayerStateHolder][holder] | Android 主线程驱动 Media3，映射播放意图、缓冲、实际播放、结束、错误、位置和音频焦点。保留低频状态与高频进度分流 |
| [MediaVideoSurface][surface] | Android 内部解析 AndroidVideoSurfaceSource，封装 ContentFrame 及其不稳定 API。公共 UI 传入不透明来源、布局参数与封面插槽，空来源也能显示封面 |

共享层不得暴露 ExoPlayer、Player.Listener、Context、Android Uri、SurfaceView 或 Activity 生命周期类型。通过已有解析器传递资源，Coil 请求和平台生命周期判断留在适配处。后续 KMP 可将视频宿主落成平台实现，iOS 可用 AVPlayer 和首帧显示信号实现同一契约。此轮无需建立 iOS 工程。首帧可见性属于当前渲染目标，不能作为跨平台全局播放状态持久化。

### 4.2 播放控制与资源安全（#14、#51、#59）

1. 在 `ConversationRoute` 对接页面可见性和导航离开。Android 以 ON_STOP 为后台边界，区分配置重建，避免普通弹窗导致误停。生命周期恢复只允许新操作。保留 ViewModel 关闭兜底，Flow 停收无法代替暂停。
2. 在用户 ShowVideo 事件发出明确的 Play，禁止由重组或恢复状态触发 Toggle。打开、暂停、关闭和重试分别表达意图。按钮在缓冲时仍能取消。依据 `playWhenReady`、播放阶段、抑制原因和错误派生 UI，单靠 `isPlaying` 无法区分暂停与等待。保留 Ended 语义。
3. 复用 `loadTrackJob`、`pendingTargetId`、`currentSource`。新选择、暂停或离开要使冲突的加载和升级失效，包括 A 已激活、B 待加载时重新操作 A。异步返回时核验请求仍有效。同一视频快速关闭再开要区分两次请求，旧退出回调不得停止新会话。
4. 在 `OverlaySceneState.triggerDismiss` 首次确认退出时统一通知宿主，覆盖 Geometry、Fade 和内部 Back。保留同步捕获手势矩形的顺序，通用 Overlay 只发事件，Conversation 判断是否为视频。不能仅在 Close 按钮或动画完成时停播。若宿主直接离开或替换目标，同样兜底。检查现有 `stopIfActive` 同时匹配 pending 和 playing 后整体 reset 的行为，避免取消 B 时误停无关 A。
5. 遵守 ADR-03。未交接的新租约在取消和失败时归还。切源、停止或销毁时先让播放器脱离旧文件，再释放原租约。暂停仍绑定的文件保持租约。保留 ≥1 分钟、剩余 ≥10 秒的会话内续播规则。短暂缓冲不当作播放完成。

### 4.3 视频封面、比例与首帧（#51）

[全屏容器][container] 当前将默认时长硬编码成 `1.milliseconds`。改用 VideoShow.totalDuration，播放器正时长优先，未知时禁用比例 Seek。VideoShow 目前只有 ID、时长和波形，需按消息 ID 取得可重新读取的缩略图来源，或传入可序列化的跨平台缩略图引用。禁止将位图、播放器或临时租约写入可恢复模型。

| 阶段 | 画面与动作 |
| --- | --- |
| Entering | 立即用同一 Coil 缩略图键显示 Poster，未命中从缩略图来源加载，缺失时显示明确占位。Poster 参与原有裁切、圆角和 Fit 动画，控件隐藏 |
| 准备与解码 | 在封面下挂载 ContentFrame，填满可用区域并用 ContentScale.Fit。保持 Surface 在组合树内，否则可能永远收不到首帧。只绑定匹配当前视频的来源，切换时清除旧帧 |
| Settled | 仅当入场完成且当前输出已渲染首帧时露出视频。用 ContentFrame 的 shutter 显示同一封面，若首帧更早到达，转场层继续覆盖至 Settled。若更晚则由 shutter 继续覆盖。避免重复请求、重复绘制或双重淡入 |
| 播放中 | 普通缓冲、暂停和 Seek 保持已显示画面，必要时叠加进度提示。换源、输出重建时重新确认当前首帧。错误时保留封面、关闭和重试入口 |
| Dismissing | 确认退出时以相同几何变换的 Poster 接管并立即停播，动画完成后再清理模型。封面可能与暂停帧不同，需实测切换。不要为截取最后一帧阻塞退出 |

使用 [Media3 1.11.1 ContentFrame][frame] 的默认 SurfaceView 和 `keepContentOnReset=false`。首帧以 [PresentationState][presentation] 对当前输出的渲染事件为准，不能用 READY、计时器或 isPlaying 猜测。缩略图允许 Crop，全屏 Poster 和视频均 Fit，允许黑边，不手动再次旋转。

**设备验证重点**　现有 ZoomableBox 和下拉过程会变换内容。SurfaceView 的裁切、变换和层级需在真实设备验证。若出现画面脱离手势或穿透封面，先检查变换作用层，再在 Android 视频宿主内对比 TextureView，记录兼容性、能耗和 HDR 代价。保留通用手势与 KMP 契约。

### 4.4 Seek 与手势（#59）

- 保留 TimelinePlayableContent 的 `interactive=false`。不重做已修复的列表波形。重点检查 PlaybackDetailBottomSheet 的波形、快进快退、预留 ASR 时间点和全屏视频控制条。
- 现有 [WaveformSlider][wave] 在按下时即提交并消费，随后每次移动都提交。改为有效区域内抬手确认点击，水平超过 Touch Slop 后才拖动，本地预览位置，松手提交一次。垂直滚动、下拉、取消、换目标不提交。拖动中避免定时进度覆盖预览。
- UI 与控制器共同限制未激活目标。移除消息 Seek 隐式 `loadAndPlay` 的语义。当前 Holder 对 Ended 后 Seek 主动 play，必须同步调整播放意图，避免 seek 后因旧意图恢复声音。
- 当前内部 ADTS 升级为持久化 M4A 会进入 `switchSourceAndPlay`。切源沿用最新意图与位置，暂停期间完成升级仍须静音。升级失败回到原来源。检查 Composer 本地草稿也调用同一接口，保留其明确的预听行为，单独验证录音、草稿、详情和消息互斥。
- 若以后需要从未激活的 ASR 时间戳直接起播，增加明确的指定位置播放动作，不放宽普通 Seek。

## 5. 本地执行顺序与 Issue 验收

先复现并记录设备、Android 版本、文件编码与方向、冷暖缓存和事件顺序。区分点击未送达、已进入 Dismissing、动画结束后播放器仍出声。调试日志只记录必要状态，避免输出私人消息、完整路径及媒体内容。

| 批次 | 修改入口 | 完成条件 |
| --- | --- | --- |
| P0 播放控制 | Controller、Holder、ConversationRoute、OverlaySceneState | 显式播放和暂停、失效请求、确认退出、资源归还可测。覆盖 #14、#51、#59 |
| P1 视频呈现 | FullScreenContainer、VideoShow、VideoFullScreenPlayer、MediaVideoSurface | 暖冷缓存、比例、首帧和退出均通过设备回归。覆盖 #51 |
| P1 点击与拖动 | TimelineMessageItem、PlaybackDetailBottomSheet、WaveformSlider、视频控制条 | 缩略图命中区和详情拖动符合约定。覆盖 #59，并回归图片链路 |

### [#14 后台播放](https://github.com/fseasy/imlog-android/issues/14)

- [ ] Audio、Voice、Video 分别在加载中、播放中、暂停时执行 Home、切应用、锁屏和离开会话。无迟到声音，返回保持暂停，手动继续位置正确。
- [ ] 旋转、分屏、权限弹窗、耳机拔出、音频焦点变化和进程恢复不重复起播。列表回收不打断收听。
- [ ] A→B→C、A→待加载 B→重新选择 A、关闭后同 ID 立即重开，最后操作生效。断点、文件租约及失败清理正确。

### [#51 视频预览](https://github.com/fseasy/imlog-android/issues/51)

- [ ] 横、竖、方形及 90°/270° 样本，含旧消息。横竖屏切换无拉伸、二次旋转或错误裁切。
- [ ] 冷缓存、暖缓存、无缩略图、解码慢、首帧先于或晚于转场、损坏文件均有可解释画面。无旧帧、人工黑屏或无限加载。区分视频内容本身的黑帧。
- [ ] Close、Back、下拉确认、下拉取消、入场时 Back、缩放后退出、来源部分可见及已回收。声音按确认时点停止，动画无跳位，重开可播放。
- [ ] 图片的缓存占位、双击、捏合、平移、单击退出和文本选择 Overlay 均无回归，图片退出不停止无关音频。

### [#59 误触与 Seek](https://github.com/fseasy/imlog-android/issues/59)

- [ ] 图像和视频的空白、备注、引用、标签、Thread、长按、快速滚动均不误开。点击缩略图只打开一次。
- [ ] A 播放时触摸 B 的列表波形、详情波形或跳转按钮，A 不被切换。视频未激活时进度条不触发加载。
- [ ] 播放、暂停、缓冲、结束、时长未知、ADTS 升级成功或失败各状态下，Seek 不改变意图。横拖一次只提交一次，取消和垂直手势零提交。
- [ ] 暂停后进度即时刷新，长媒体续播与显示一致。草稿预听、录音和详情无回归。

控制器使用假 Holder、可延迟的解析器和租约计数做单元测试。Compose 测试覆盖点击分发、拖动和 Overlay 阶段。实现后运行 `./gradlew :app:testDebugUnitTest :app:assembleDebug`，真机验证首帧、画面合成、声音和生命周期。各 Issue 单独记录验证版本、设备、复现步骤和测试结果，满足对应清单后再关闭。文档合入不等于问题解决。

[lease]: NO.03-message-attachment-cache-file-lease.md
[timeline]: NO.04-message-timeline-design.md
[asr]: NO.05-message-caption-asr-storage.md
[overlay]: ../../app/src/main/kotlin/top/fseasy/imlog/ui/components/overlaylayout/OverlaySceneState.kt
[thumb]: ../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/timeline/item/MediaThumbnailContent.kt
[image]: ../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/messagepresentation/fullscreen/ImageFullScreenViewer.kt
[row]: ../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/timeline/item/TimelineMessageItem.kt
[controller]: ../../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/media/player/MediaPlaybackControllerImpl.kt
[holder]: ../../app/src/main/kotlin/top/fseasy/imlog/data/media/player/ExoPlayerStateHolder.kt
[surface]: ../../app/src/main/kotlin/top/fseasy/imlog/ui/components/MediaVideoSurface.kt
[container]: ../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/messagepresentation/fullscreen/FullScreenContainer.kt
[wave]: ../../app/src/main/kotlin/top/fseasy/imlog/ui/components/waveform/WaveformSlider.kt
[frame]: https://github.com/androidx/media/blob/1.11.1/libraries/ui_compose/src/main/java/androidx/media3/ui/compose/ContentFrame.kt
[presentation]: https://github.com/androidx/media/blob/1.11.1/libraries/ui_compose/src/main/java/androidx/media3/ui/compose/state/PresentationState.kt
