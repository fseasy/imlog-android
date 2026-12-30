# Conversation 消息交互改造与验收

2026-12-30 · 已实现 [ADR-06](../ADR/NO.06-message-actions-and-editing.md) 的四项选择，沿用 ADR-05 的 V5 数据库。[验收记录](../../reviews/conversation-message-actions.md) 区分了已验证的行为和待验证的设备场景。

## 1. 操作入口与状态归属

[MessageAction](../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/MessageAction.kt) 定义卡片和菜单的操作。复制、引用、外部打开由 [ConversationRoute](../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/ConversationRoute.kt) 当次执行。长按定位不改变输入法，打开详情或编辑时再收起输入法及附件面板。列表保留分组、分页、引用跳转和滚动策略，展示期间只更新最新消息标识，退出时不补跳。

[MessageSession](../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/MessageSession.kt) 属于按用户和话题隔离的 ConversationViewModel。SavedStateHandle 只存消息 ID 与目的地。编辑输入、保存进度留在内存。全屏交给 OverlayLayout，在退出动画结束时关闭对应目标。其他弹层由 [MessageDetailRoute](../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/MessageDetailRoute.kt) 分派。加载失败可重试，目标不存在或不允许该操作时退出。

## 2. 阅读和播放

- [正文阅读页](../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/fullscreencontainer/MessageReader.kt) 统一处理选择与复制。只恢复位置和选区，按原文复制。达到 32,000 码点或 1,000 行时按块排版，边界见 [TimelineTextPolicy](../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/timeline/item/TimelineTextPolicy.kt)。
- [卡片映射](../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/timeline/TimelineMessageMapper.kt) 优先完整展示描述，只有语音和音频允许显示转写预览。是否有结果由非 NULL 预览标识，预览为空白时仍可访问全文。
- [播放详情](../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/VoiceDetailBottomSheet.kt) 和 [视频全屏](../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/fullscreencontainer/VideoFullScreenPlayer.kt) 共用 [转写区域](../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/TranscriptSection.kt)。语音和音频进入详情即订阅，视频展开转写后才订阅。分段定位使用当前媒体有效时长。ADR-07 的流式任务不在本次范围内。

## 3. 编辑与写入

[编辑面板](../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/MessageEditorSheet.kt) 只编辑一个字段。输入校验和后缀拆分见 [MessageEditing](../../app/src/main/kotlin/top/fseasy/imlog/domain/model/message/MessageEditing.kt)。[MessageNote.sq](../../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/MessageNote.sq) 按话题、发送者、类型和删除状态更新目标字段与属性时间。改名还要求文件已落盘，保留原后缀。正文编辑不会调用发送流程，原引用及主草稿不参与此次写入。

## 4. 交付检查

以下均为改造后需要验证的目标。已有 ADR-05 测试不能替代新交互验收。

- [ ] 纯逻辑测试覆盖六类消息、自己和他人、已落盘和处理中、Caption 空白与转写组合。卡片和菜单对同一意图给出相同目的地。复制、引用和外部打开不会被恢复时重放。
- [ ] 从历史页打开正文、音频详情，再触发分页刷新、移出窗口、旋转、进程重建。目标仍可按 ID 打开。消息失效时退出，数据库失败时允许重试。大段正文不进入 Saved State。
- [ ] 详情或编辑打开时底层列表不跳动。返回只关闭当前操作。图片、视频转场、缩放、播放器和主 Composer 草稿均无回归。
- [ ] 短文、折叠正文、超长单行、千行日志、CRLF、尾空格、Emoji 和剪贴板失败均验证。两个正文入口复制结果一致。普通模式可连续选中，分块模式明确选择范围。
- [ ] Caption 不出现全文按钮。验证长度边界、换行、存量超长描述、空白清空后迟到生成、只改文件名不写描述。Text 不出现描述编辑。
- [ ] 语音或音频在一次持续订阅内从无结果到有结果、替换、删除转写，播放器仍可用。切换 A、B 不串文。视频始终有画面，不进入音频 Sheet。分段定位用真实媒体核对实际听到或看到的位置。
- [ ] 编辑失败、重复点击、返回、下滑、旋转、进程中断、目标零行均保护原值和主草稿。检查引用、摘要、检索、已读、顺序、物理路径及外部打开行为。
- [ ] 分别编辑有引用和无引用的已发送消息。面板无新增、移除或更换引用的入口，保存后 quoted_message_id 原样保留。主输入框原有草稿的引用独立保留，仍可取消或更换。
- [ ] 运行 Gradle 的 :app:testDebugUnitTest、:app:verifyDebugSqlDelightDbMigration、:app:assembleDebug。记录自动化结果和仍需设备验证的项目，交付前检查整体差异。
