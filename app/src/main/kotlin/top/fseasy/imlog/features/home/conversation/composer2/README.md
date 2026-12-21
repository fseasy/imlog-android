# Conversation Composer (`composer2`) 架构与事件流备忘

> 涵盖 `composer2.simplestyle`（UI 表现层）与 `ComposerCoordinator` / `VoiceComposerStateHolder` / `VoiceRecordingCoordinator`（业务协调与录制控制层）。
> 本文档聚焦**层级边界、状态归属与事件响应位置**，不绑定具体碎文件细节。

---

## 一、宏观分层与职责边界（谁管什么 / 谁不管什么）

自顶向下共 5 个核心层级，严格遵循**单向数据流（状态向下，事件向上）**：

```text
  [ ConversationRoute ]               宿主路由：消费一次性 UiEvent（震动/Toast/退栈），同步列表底部高度
           ▲  UiEvent                        │  onTapEmptyArea / onBaseHeightPxChanged
           │                                 ▼
  [ SimpleComposer (simplestyle) ]    纯 UI 与手势层：三段式/输入态/附件浮层/Quote/全屏按住说话 Overlay
           ▲  DockUiState + 高频 Provider    │  ComposerAction / Focus / HoldGesture
           │                                 ▼
  [ SimpleComposerUiStateHolder ]     UI 状态合成层：把业务 StateHolder 与本地 UI 状态(面板/焦点)拼成 DockState
           │                                 ▲
           ▼                                 │
  [ ComposerCoordinator ]             业务聚合与发送边界：管理 Text / Quote / Voice 三大草稿与跨层发送协调
           │                                 │  (注入 sendVoiceDraft / onSendUiEvent)
           ▼                                 ▼
  [ VoiceComposerStateHolder ]        语音草稿状态机：裁决录音启停竞态、计算录音时长、发射业务级 UiEvent
           │
           ▼  start / stop / cancel / guarding
  [ VoiceRecordingCoordinator ]       硬件录制门面（单例）：封装 AudioRecorder 与前台守护 Guardian
```

### 各层明确边界

1. **宿主路由层（`ConversationRoute` / `ConversationContent`）**
   * **负责**：通过 `ObserveAsEvents` 消费 `ConversationUiEvent`（真正调用系统震动、弹 Snackbar、打开外部文件、PopBackStack）；接收 `composerBaseHeightPx` 垫高消息列表底部；在点击空白/拖列表/全屏看图时触发收起动作（清焦点 + 关附件菜单）。
   * **不管**：不关心草稿内容、录音状态或面板形态。

2. **UI 表现层（`composer2.simplestyle` + `HoldToSpeakOverlay` + 手势）**
   * **负责**：渲染 4 种视觉形态（三段式居中 / 全宽输入框 / `VoiceNoteBar` / 全屏径向录音 Overlay）；管理附件向上浮动菜单；拦截 Android 权限弹窗、系统选择器（`ActivityResultContracts`）以及**纯手势级瞬态反馈**（划过阈值震动、松手结束震动、返回键收起空键盘）。
   * **不管**：不决定何时真正开始/结束录音、不推算附件真实类型（只传递 `AttachmentHint`）、不持久化任何草稿、不发射“开录成功震动”。

3. **UI 状态合成层（`SimpleComposerUiStateHolder`）**
   * **负责**：把底层 `ComposerCoordinator` 中的文本、引用、语音状态与纯 UI 开关（附件菜单显隐、软键盘焦点等）聚合成 `ComposerDockState`；向外转发 `VoiceNoteAction` 并向 UI 暴露高频采样流。
   * **不管**：不执行网络/数据库发送，不直接操作硬件录音器。

4. **业务协调与发送边界（`ComposerCoordinator`）**
   * **负责**：
     * 作为唯一依赖聚合器，通过 `CloseableScope` 统一托管三大平行草稿 Holder（`TextDraft`、`QuoteDraft`、`VoiceComposer`）的生命周期；
     * 冷启动从 DB 恢复文本与引用草稿（语音草稿由 `VoiceComposerStateHolder` 自行恢复）；
     * 承接所有**最终发送**（`sendTextMessage` / `sendAttachments` / `sendVoiceDraft`），并在发送成功后安全清理文本与引用草稿。
   * **不管**：**完全不知道 UI 长什么样**（不知道是否展开、不知道菜单开没开、不管焦点/键盘/动画）。

5. **语音状态机（`VoiceComposerStateHolder`）**
   * **负责**：维护 `draftState` 有限状态机；裁决录音初始化期间的“快按快停”竞态；拼接续录（`Appending`）基础波形与时长；在**关键业务节点**通过 `onSendUiEvent` 向外发射一次性事件（真正开录震动、草稿恢复提示、录音失败提示）。
   * **不管**：不负责发送成功后的清理（只消费 `sendVoiceDraft: Result<Unit>` 的成功/失败结果），不直接调用 Android 震动/Toast API。

6. **硬件门面层（`VoiceRecordingCoordinator`）**
   * **负责**：单例托管 `AudioRecorder` 与 `RecordingGuardian`（前台保活通知），保证 `guarding` / `stopGuarding` 原子幂等；暴露全局 `recordingSnapshot`。
   * **不管**：不知道“草稿”、“引用”、“会话”、“震动”或任何 UI 概念。

---

## 二、事件响应全景图（到底在哪里处理？）

遇到“某个动作到底是谁响应的”记不住时，直接查这张表：

| 动作 / 事件 | 最先捕获层 | 真正处理 / 裁决层 | 最终副作用 / 落点 |
| :--- | :--- | :--- | :--- |
| **点 `T` / 打字 / 清空回缩** | `simplestyle` (`IdleThreeActionDock` / `InputBar`) | **`SimpleComposerDock` 本地 UI 态**（`isManualTypingRequested` / `isTextFieldFocused` / `hasText`）+ `UiStateHolder` | 展开/收起输入框；按系统返回键且无字时主动 `clearFocus()` 缩回三段式；**有草稿则保持展开** |
| **点消息「引用」/ 点 `×` 取消** | `Timeline` / `QuotedMessageBanner` | **`QuoteDraftStateHolder`**（由 `ComposerCoordinator` 持有） | 更新 `dockState.quotedMessage`；空闲态悬浮在三段式上方，展开态无缝融进大卡片 |
| **发送文本 / 发送附件** | `ComposerActionArea` / `AttachmentFloatingMenu` | **`ComposerCoordinator`**（切 `applicationDefaultScope` 调 UseCase） | 落库成功后 `*IfMatches` 清理草稿与引用；失败保留草稿并发 `ShowComposerSendFailureNotice` |
| **附件类型推断** | `AttachmentFloatingMenu`（只传 `AttachmentHint`） | **`SendPickedAttachmentsUseCase`**（Domain 层） | 将 `VisualMedia` / `Exact(Audio)` / `AutoDetect` 严格解析为具体 `MessageType.Attachment` 叶子对象 |
| **按住 `🎤` (0ms) 启动录音** | `holdToRecordGesture` (`awaitFirstDown`) → `SimpleComposer` | **权限校验在 UI**；**启动与竞态裁决在 `VoiceComposerStateHolder`** | UI 立即弹出 `HoldToSpeakOverlay`；底层异步 `startAndGuarding`，成功转入 `OsNativeStartedAction.Recording` |
| **划过 Lock / Cancel 阈值** | `holdToRecordGesture` (`onMove`) | **`SimpleComposer` 计算 `RadialGeometry` → 传入 `HoldToSpeakOverlay`** | **仅在 `SimpleComposer` (`MoveHoldToTalkTouch`) 触发 `GestureThresholdActivate` 震动**（Overlay 内不重复震） |
| **松手结束（发送/取消/锁定）** | `holdToRecordGesture` (`onRelease`) | **UI 瞬态收尾在 `SimpleComposer`**；**业务终态在 `VoiceComposerStateHolder`** | `SimpleComposer` 立即收起 Overlay 并触发轻量 `GestureEnd` 震动；后端异步落盘不补震 |
| **真正开录成功震动** | `VoiceComposerStateHolder.init` 监听 `draftState` | **`VoiceComposerStateHolder`**（`ActiveRecording && OsNativeStartedAction.Recording`） | 发射 `ConversationUiEvent.Vibrate` → **`ConversationRoute`** 执行系统震动 |
| **录音异常 / 草稿恢复提示** | `VoiceComposerStateHolder` | **`VoiceComposerStateHolder`** 发射 `UiEvent` | **`ConversationRoute`** 弹 Snackbar（含 quarantined 文件跳转操作） |

---

## 三、关键机制与防踩坑备忘

### 1. 震动（Haptic）为什么分成两套地方写？
* **开录震动不能放 UI `StartHoldToTalk`**：按下瞬间底层 `AudioRecord` 还没 `start()` 成功（存在 50~200ms 初始化延迟，且可能被占用失败）。放进 `VoiceComposerStateHolder` 监听 `draftState` 真正落地为 `OsNativeStartedAction.Recording` 时再发 `ConversationUiEvent.Vibrate`，可以天然过滤掉**启动失败**和 **<100ms 极快松手取消（`DiscardUntileStarted`）**，且不怕屏幕旋转误震。
* **过阈值震动与松手震动放在 UI 层**：`GestureThresholdActivate` 和 `GestureEnd` 属于手指接触屏幕的即时物理反馈，必须 0ms 响应。注意**不要在 `HoldToSpeakOverlay` 内部再监听 `confirmedTarget` 震一次**，否则会双震。
* **正常结束不从底层补震**：`GestureEnd` 已经完成收尾，底层异步 `stop()` 完成后再震会产生“二次震动”拖沓感；只有**被动终止**（达到最大时长上限或异常中断）时才适合由状态机补发提示震动。

### 2. 协程作用域分离与防误删（`ComposerCoordinator`）
* **`viewModelScope`**：用于拉取草稿、监听状态、启动录音。页面销毁即取消。
* **`applicationDefaultScope`**：用于 `sendTextMessage`、`sendAttachments` 以及语音持久化。**原因**：用户点完发送立刻按返回退出会话时，必须保证消息写库不被 `viewModelScope` 取消。
* **`*IfMatches` 幂等清理**：发送成功回调回来时，用 `clearTextIfMatchesInMainThread(currentText)` 和 `clearQuotedMessageIfMatches(quotedMessageId)` 比对，防止发送期间用户已经输入新草稿或引用了新消息而被误清。

### 3. 录音启停竞态协议（`VoiceRecordingCoordinator`）
* `AudioRecorder.start()` 是挂起耗时操作；**在 `start()` 未返回成功前，严禁直接调用 `stop()` / `cancel()`**（否则底层校验无活跃录音会抛异常，或错杀随后才起来的录音实例）。
* 竞态完全由 `VoiceComposerStateHolder.startActiveRecordingOrRollback` 的 `draftStateStore` 吸收：启动期间用户的取消/停止意图先暂存为 `BeforeOsNativeStartedAction`（如 `DiscardUntileStarted` / `StopUntileStarted`），等 `startRecordingExecutor` 结束后在 `NonCancellable` 块里统一交接给 `launchAbortActiveRecording` 收尾，并由 `RecordingGuardian` 的 `AtomicBoolean` 兜底关闭保活服务。

### 4. UI 布局高度与渲染性能红线
* **悬浮层不计入 Dock 高度**：`AttachmentFloatingMenuOverlay` 和 `HoldToSpeakOverlay` 必须在 `SimpleComposerDock` 外部全屏 `Box` 中渲染；只有 `SimpleComposerDock` 自己挂载 `.navigationBarsPadding().imePadding()` 和 `onSizeChanged { onBaseHeightPxChanged(it.height) }`，保证展开附件菜单或录音时聊天列表不会发生 bottomPadding 跳变。
* **高频流零重组**：`pulseProvider`、`recordingDurationProvider`、`playPositionProvider`、`evaluationProvider` 一律用 Lambda 下传到最内层 `drawBehind` / `graphicsLayer` / `LiveDurationText` 再读取，禁止在父级 Composable 读取 `.value`。
* **阴影防裁切**：`DockFloatingContent` 的 `AnimatedContent` 使用 `SizeTransform(clip = false)` 过渡高度，外层不再套 `.animateContentSize()`，防止裁切卡片四周的 `dropShadow`。
* **颜色边界**：常规界面走 `MaterialTheme.colorScheme`；恒暗浮层 `HoldToSpeakOverlay` 固定复用 `Color.kt` 的 `*Dark` 常量（不随浅色模式反转为黑字）。
