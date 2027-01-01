# ADR-08 时间线媒体播放、视频首帧与全屏转场

| 项目 | 内容 |
| --- | --- |
| 状态 | Accepted，已实现，待编译、测试和真机验收 |
| 日期 | 2026-12-30 |
| 实施基线 | [feat/message-composer-opt @ 8c1b82d](https://github.com/fseasy/imlog-android/tree/8c1b82d5cfb85c490c73ea51a9533bb36a8964b3) · Conversation · Media3 1.11.1 |
| 关联 | [#14 后台播放](https://github.com/fseasy/imlog-android/issues/14) · [#51 视频预览](https://github.com/fseasy/imlog-android/issues/51) · [#59 误触与 Seek](https://github.com/fseasy/imlog-android/issues/59) |
| 前置决策 | [ADR-03 附件租约][lease] · [ADR-04 时间线][timeline] · [ADR-05 Caption 与 ASR][asr] |

**保留每个 Conversation 的单播放器和自研 OverlayLayout。播放限于前台，返回后保持暂停。视频入场用静态封面，确认退出时暂停并保留当前帧，Android 用 Media3 PlayerSurface 等比显示并监听首帧。播放规则放在可迁移到 KMP 的现有控制器中。**

## 修改历史

| 日期 | 决定 | 原因与取舍 |
| --- | --- | --- |
| 2026-12-30 | 初版提出前台播放、封面转场及 Seek 时从 ADTS 切到 M4A | 解决后台出声、误触和首帧问题，优先考虑定位精度 |
| 2027-01-01 | 沿用 PlayerSurface，确认退出时立即暂停，保留当前帧完成动画 | 复用已有转场，避免退场时画面跳回封面或声音持续到动画结束 |
| 2027-01-01 | 选择 B 立即停止 A，加载、播放和失败共用一个目标。播放阶段与播放意图分开 | 避免同时维护正在播放的 A 和待播的 B。B 失败或取消后保持静音，想听 A 需重新选择 |
| 2027-01-01 | 一次加载期间固定文件，取消 Seek 触发的升级及失败回切 | 避免同时持有两份租约、等待解码和回切竞态。接受原始 ADTS 定位可能不够精确，下一次加载优先使用已生成的 M4A |
| 2027-01-01 | 保留未发送语音的试听按钮。草稿与消息均须先点播放才能拖动 | 阻止误触波形抢占其他媒体，暂停时可静音定位 |
| 2027-01-01 | 缩略图处理短按，消息行处理长按，Overlay 只负责转场几何 | 点击命中由实际布局决定，避免普通点击依赖转场坐标注册 |

## 1. 背景与适用版本

用户在时间线切换语音、音频和视频时，需要知道哪条消息正在发声，能立即停止，并能在全屏看到比例正确的画面。后台出声、误触切歌和退出后仍播放会影响私人记录的使用。全屏闪黑和画面拉伸则让用户难以判断视频是否已打开。

### 1.1 Conversation 当前实现与改动范围

| 功能 | 8c1b82d 已有行为 | 本次处理 |
| --- | --- | --- |
| 全屏转场 | 图片和视频均已注册目标，`ConversationRoute` 在 `onDismissFinished` 才清空模型 | 保留时序，补齐视频封面与首帧交接 |
| 打开视频 | ShowVideo 创建 VideoShow，播放按钮调用 Toggle | 用户打开时显式播放一次，恢复界面时保持静音 |
| 视频方向 | `data/storage/metaresolver/VideoUtil` 已按 90°/270° 交换宽高 | 回归方向，旧数据按样本排查 |
| 列表波形与进度 | 列表已禁用波形交互，Holder 已同步 Seek 和位置跳变，控制器已读取续播缓存并取消旧加载 | 保留并回归，重点修正详情与全屏控制条的 Seek 行为 |
| 关闭视频 | 按钮已有 48dp 热区和 dismiss 回调，退出链路缺少停止视频的联动 | 确认退出时暂停对应视频，真机验证是否另有点击丢失 |

以上为基线静态审查。第 5 节清单仍待验收，修改历史不代表已通过设备验证。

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

基线版本的 [TimelineMessageItem][row] 把打开预览绑定在整行，点击空白也可能打开媒体。现在由缩略图直接响应短按，行级菜单在长按成立后拦截抬手事件。

决定将打开预览限定在实际缩略图矩形内，视频播放图标和时长角标都属于它。整行保留长按菜单。保持单一点击分发路径，避免父子各打开一次。手势由系统滑动阈值判定，滚动、取消、长按及已消费的子项点击均不得打开媒体。保留可访问的点击语义和长按操作。不要靠固定延迟消除误触。

## 3. 播放行为契约

| 事件 | 预期行为 |
| --- | --- |
| 时间线滚动或打开图片 | 当前语音、音频继续，列表项回收不销毁播放器 |
| 切换播放目标 | 立即取消旧加载或停止旧媒体并释放租约，再解析新目标。取消或失败均不自动恢复旧媒体 |
| 用户点开视频 | 显示封面并明确请求播放一次。加载失败保留封面和重试。录音中只允许查看 |
| 手动暂停、缓冲中取消播放 | 即使尚未出声，也清除播放意图。准备完成后保持暂停 |
| Home、切 App、锁屏、离开会话 | 取消待播请求，暂停当前媒体并记住位置。离开会话同时结束视频预览。返回前台不自动出声 |
| 配置变更、进程重建 | 同一存活会话的纯配置变更保留意图与进度。进程恢复、恢复序列化的视频展示目标 只恢复界面，等待用户播放 |
| Close、Back、下拉确认 | 确认退出时取消待播请求或立即暂停当前视频。下拉回弹不暂停。重复退出无副作用 |
| 消息与语音草稿 Seek | 仅已激活且时长有效的目标可定位。播放中继续，暂停及结束后保持静音。拖动不加载文件 |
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
| [MediaVideoSurface][surface] | Android 内部封装 PlayerSurface，读取解码显示比例，向全屏组件报告当前输出的首帧可见性 |

共享层不得暴露 ExoPlayer、Player.Listener、Context、Android Uri、SurfaceView 或 Activity 生命周期类型。通过已有解析器传递资源，Coil 请求和平台生命周期判断留在适配处。后续 KMP 可将视频宿主落成平台实现，iOS 可用 AVPlayer 和首帧显示信号实现同一契约。此轮无需建立 iOS 工程。首帧可见性属于当前渲染目标，不能作为跨平台全局播放状态持久化。

### 4.2 播放控制与资源安全（#14、#51、#59）

1. 在 `ConversationRoute` 对接页面可见性和导航离开。Android 以 ON_STOP 为后台边界，区分配置重建，避免普通弹窗导致误停。生命周期恢复只允许新操作。保留 ViewModel 关闭兜底，Flow 停收无法代替暂停。
2. 用户打开视频时显式调用 `play`，重组和进程恢复不触发播放。用 `PlayerStatus` 表达空闲、加载、缓冲、就绪、结束、错误。用 `wantsPlayback` 表达播放意图。加载中可取消，缓冲中可暂停，结束和错误时清除意图。平台用 `isPlaying` 控制进度更新。
3. `playingId` 标识唯一目标。选择新目标先取消 `loadTrackJob`、解除旧文件绑定并归还租约，再解析新目标。异步解析返回时检查任务是否有效。A → 加载 B → 重新选择 A 会重新加载 A，按续播规则定位。
4. `OverlaySceneState.triggerDismiss` 首次确认退出就通知宿主，覆盖 Geometry、Fade 和系统返回。宿主校验展示对象及目标 ID，暂停匹配的视频。动画结束后清理展示对象。旧退出回调不得影响重新打开的同 ID 视频。
5. 遵守 ADR-03。未交接的租约在取消和失败时归还。暂停、继续、拖动和原地重播保持当前文件与租约。切换目标、重试或销毁时先让播放器脱离旧文件，再释放租约。保留总时长 ≥1 分钟、剩余 ≥10 秒的会话内续播规则。

### 4.3 视频封面、比例与首帧（#51）

[全屏容器][container] 从消息详情取得缩略图、宽高和时长。优先使用播放器报告的有效时长，未知时允许播放，禁用比例 Seek。恢复模型不保存位图、播放器或租约。

| 阶段 | 画面与动作 |
| --- | --- |
| Entering | 立即用同一 Coil 缩略图键显示 Poster，未命中从缩略图来源加载，缺失时显示明确占位。Poster 参与原有裁切、圆角和 Fit 动画，控件隐藏 |
| 准备与解码 | 只为当前已绑定的视频挂载 PlayerSurface。先按消息宽高布局，解码后按显示比例等比适配 |
| Settled | 入场结束且当前输出已渲染首帧时撤下封面，两个条件缺一不可 |
| 播放中 | 普通缓冲、暂停和 Seek 保持已显示画面，必要时叠加进度提示。换源、输出重建时重新确认当前首帧。错误时保留封面、关闭和重试入口 |
| Dismissing | 立即暂停并保留当前帧随转场缩回，尚无首帧时沿用封面。动画结束后清理展示目标 |

首帧依据 Media3 的 `onRenderedFirstFrame` 和当前媒体 ID 确认。缩略图允许 Crop，全屏封面和视频均等比适配，允许黑边，不手动再次旋转。

**设备验证重点**　现有 ZoomableBox 和下拉过程会变换内容。SurfaceView 的裁切、变换和层级需在真实设备验证。若出现画面脱离手势或穿透封面，先检查变换作用层，再在 Android 视频宿主内对比 TextureView，记录兼容性、能耗和 HDR 代价。保留通用手势与 KMP 契约。

### 4.4 Seek 与手势（#59）

- 保留 TimelinePlayableContent 的 `interactive=false`。不重做已修复的列表波形。重点检查 PlaybackDetailBottomSheet 的波形、快进快退、预留 ASR 时间点和全屏视频控制条。
- [WaveformSlider][wave] 在有效区域内抬手确认点击，水平超过 Touch Slop 后才拖动，本地预览位置，松手提交一次。垂直滚动、下拉、取消、换目标不提交。
- UI 与控制器共同限制定位。结束后定位前清除平台播放意图，只有明确重播才从头播放。
- 草稿试听指录完但尚未发送时，在输入栏点播放听录音。和消息使用同一套定位规则。文件只在加载时解析，后台转封装完成不影响当前绑定。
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
- [ ] A→B→C、A→加载 B→重新选择 A、同 ID 立即重开，最后操作生效。B 加载时 A 已停止，B 失败或取消后 A 不恢复。断点、租约和失败清理正确。

### [#51 视频预览](https://github.com/fseasy/imlog-android/issues/51)

- [ ] 横、竖、方形及 90°/270° 样本，含旧消息。横竖屏切换无拉伸、二次旋转或错误裁切。
- [ ] 冷缓存、暖缓存、无缩略图、解码慢、首帧先于或晚于转场、损坏文件均有可解释画面。无旧帧、人工黑屏或无限加载。区分视频内容本身的黑帧。
- [ ] Close、Back、下拉确认、下拉取消、入场时 Back、缩放后退出、来源部分可见及已回收。声音按确认时点停止，动画无跳位，重开可播放。
- [ ] 图片的缓存占位、双击、捏合、平移、单击退出和文本选择 Overlay 均无回归，图片退出不停止无关音频。

### [#59 误触与 Seek](https://github.com/fseasy/imlog-android/issues/59)

- [ ] 图像和视频的空白、备注、引用、标签、Thread、长按、快速滚动均不误开。点击缩略图只打开一次。
- [ ] A 播放时触摸 B 的列表波形、详情波形或跳转按钮，A 不被切换。视频未激活时进度条不触发加载。
- [ ] 播放、暂停、缓冲、结束、时长未知时 Seek 不改变意图。横拖只提交一次，取消和垂直手势零提交。ADTS 播放期间生成 M4A 后拖动仍使用原文件，下次加载选用 M4A。
- [ ] 暂停后进度即时刷新，长媒体续播与显示一致。首次拖动草稿不打断消息，点播放后可拖动，暂停后拖动保持静音。录音和详情无回归。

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
