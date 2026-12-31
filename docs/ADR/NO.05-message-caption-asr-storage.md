# ADR-05 消息描述与语音转写的持久化

| 项目 | 内容 |
| --- | --- |
| 状态 | Accepted，已实现（数据库 V5） |
| 日期 | 2026-12-30 |
| 关联决策 | [ADR-04 §2.3 时间线展示规则](NO.04-message-timeline-design.md#23-消息描述转写与独立消息) |
| 范围 | 消息模型、SQLDelight 存储、时间线分页、详情与检索 |

关联决策见 [ADR-06 消息菜单、阅读与编辑](NO.06-message-actions-and-editing.md) 和 [ADR-07 实时转写](NO.07-streaming-transcription.md)。前者规定视频卡片只展示描述，后者讨论任务中间结果。两者均保留 V5 的最终结果存储约定。实施交接见 [Conversation 消息交互改造与验收](../v1-impl/conversation-message-actions.md)。

## 1. 背景

每条消息只有一个主体。用户在分享页为一批图片填写的备注，按发送顺序成为最后一条独立文本消息，有自己的消息 ID，可以单独引用或删除。用户通过消息菜单添加的描述和 AI 对该附件生成的描述都属于这条附件消息，统一称为 Caption。

[MessageContent](../../app/src/main/kotlin/top/fseasy/imlog/domain/model/message/MessageContent.kt) 已区分附件描述和可播放内容的转写预览。[AsrTranscript](../../app/src/main/kotlin/top/fseasy/imlog/domain/model/message/AsrTranscript.kt) 还保存完整文本和带开始时间的分段。时间线需要快速读取短文本，只有详情、检索和导出等操作需要完整转写。

## 2. 决策

**在 `messages` 增加 `caption` 和 `asr_preview` 两列，完整转写存入独立的 `message_asr_transcripts` 表。** 两种属性可同时存在。时间线只展示其中一种，Caption 优先。

### 2.1 消息主表

| 列 | 存储约定 | 用途 |
| --- | --- | --- |
| `text` | 现有 TEXT，可空 | 仅存 Text 消息正文，包括分享时独立发送的备注。附件消息不写此列 |
| `caption` | 新增 TEXT，可空 | Image、Video、Voice、Audio、GenericFile 的当前描述 |
| `asr_preview` | 新增 TEXT，可空 | Voice、Audio、Video 的转写预览，由完整转写派生 |

支持某个字段只表示该消息类型可以承载它。哪些类型默认启动识别由产品另行决定。Text 消息的两个新字段始终为 NULL。

### 2.2 完整转写表

每条消息最多关联一份当前转写。没有结果时不创建记录。

| 列 | 约束 | 用途 |
| --- | --- | --- |
| `message_id` | TEXT PRIMARY KEY NOT NULL，引用 `messages.id`，ON DELETE CASCADE | 唯一标识所属消息 |
| `full_text` | TEXT NOT NULL | 完整转写，是预览和全文检索的来源 |
| `segments` | TEXT，可空 | 按开始时间排序的 JSON 数组，每段保存 `startTimeMs` 和 `text`。无分段时存 NULL，映射为空列表 |
| `updated_at` | INTEGER NOT NULL | 本次转写结果写入时间，沿用项目的时间戳约定 |

分段用于详情展示和点击定位播放。共享层负责序列化和时间单位转换。当前无需逐段查询或独立编辑，暂不引入分段表。

### 2.3 时间线与详情

沿用 [TimelineMessageMapper](../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/timeline/TimelineMessageMapper.kt) 的单个可空 `note`。每次根据当前值选择一次。NULL、空串和纯空白在展示时都视为无内容。

| Caption 有内容 | ASR Preview 有内容 | 时间线附加文字 |
| --- | --- | --- |
| 有 | 有 | 仅 Caption |
| 有 | 无 | 仅 Caption |
| 无 | 有 | 仅 ASR Preview，最多两行，超出省略 |
| 无 | 无 | 不显示，不留空位 |

上表的预览分支仅适用于 Voice 和 Audio。Video 仍存储预览，但卡片只显示 Caption，已有结果在全屏播放器展开。语音和音频清空 Caption 后，已有非空白转写预览立即可见。随后添加描述，卡片切回 Caption。切换展示不删除或改写任何转写数据。完整转写通过消息 ID 按需读取，即使预览被 Caption 隐藏，用户仍可从详情访问全文。

[分页查询](../../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/MessagePaging.sq) 只增加主表的两列投影，不关联完整转写表，也不逐条补查。检索覆盖正文、Caption 和完整转写，按所属消息返回结果，避免预览重复命中。

## 3. 写入与生命周期

### 3.1 Caption 的编辑优先级

| 持久化值 | 含义 | 允许后台自动填充 |
| --- | --- | --- |
| NULL | 尚未设置 | 允许 |
| 空字符串 | 用户明确清空 | 禁止 |
| 非空白文本 | 当前有效描述 | 禁止 |

手动编辑和自动生成均完整保存有效描述，不设字数或行数上限。原先为控制卡片高度设置的写入限制已取消，时间线按排版折叠。决策演进见 [ADR-06 §3.1](NO.06-message-actions-and-editing.md#31-描述的记录与阅读)。用户通过菜单保存纯空白输入时写入空字符串。仅关闭编辑器不写入。读取时保留 NULL 和空字符串的区别，展示层统一判断空白。暂不增加 `caption_source`。

自动生成任务在**写入时**同时校验消息存在、未删除且 Caption 仍为 NULL，避免迟到的结果覆盖人工编辑或清空操作。没有有效生成结果时不写入。用户主动重新生成时，只有描述自发起后未被修改才可替换，失败时保留原值。

### 3.2 ASR 的一致性

- 完整结果就绪后，从 `full_text` 取前 200 个 Unicode 码点作为预览上限，避免截断代理对。两行限制由 UI 独立执行。
- 在同一事务中保存全文、分段和主表预览。删除转写时，同一事务删除结果行并将预览置为 NULL。任一步失败都保留上一次完整结果。
- 流式中间文本不逐字写入消息主表，避免反复使分页数据失效。重试或重新识别失败时不清空已有结果。

### 3.3 消息生命周期

- 修改描述或转写时更新 `attributes_updated_at`，保持原消息 ID、`created_at`、话题排序和已读位置不变，不产生新消息或 Thread 回复。
- 后台写入须在事务内确认原消息仍有效。消息已删除时丢弃结果，不能留下孤立转写。
- [消息表](../../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/Message.sq) 目前支持逻辑删除。详情、检索和导出都必须排除已逻辑删除的消息。物理删除原消息时由外键级联清理完整转写。

## 4. 取舍与迁移

把完整转写和分段放进主表会让长录音显著增大消息行。把所有属性移到扩展表则会给时间线分页增加关联查询。选定方案保留主表直接渲染的便利，代价是额外存储一份有上限的预览，并承担事务维护责任。若将来需要按分段独立检索、编辑或保存多版本转写，再评估拆表。

迁移时为存量消息的两列保留 NULL，扩展表初始为空。不根据旧附件行的 `text` 猜测用户意图，不自动拆分、搬移或清除旧值。若需要恢复早期分享测试版写入的备注，另行确认数据范围和转换规则。

## 5. 实现验收

[消息仓库](../../app/src/main/kotlin/top/fseasy/imlog/domain/repository/MessageRepository.kt) 提供话题内关键词检索、按消息 ID 观察转写及写入最终结果的接口。主动重新生成时传入发起时的描述快照，同时比对原值与属性更新时间。若期间更新了其他消息属性，也会保守地放弃本次生成结果。自动填充只允许写入尚未设置的描述。

[集成测试](../../app/src/test/kotlin/top/fseasy/imlog/data/commonmain/repository/MessageNoteTest.kt) 覆盖数据库读写和时间线映射。两行省略和点击分段定位需在设备上验证。

1. 分享两张图片并填写备注，按顺序得到两条图片消息和一条文本消息。两张图片的 Caption 均未设置。留空时只有两条图片消息。
2. 覆盖 §2.3 的四种组合和纯空白输入。添加、清空 Caption 后验证预览切换，完整转写仍可读取和检索。
3. 自动生成期间用户编辑或清空描述，迟到的结果不能覆盖用户操作。重启后仍能区分未设置和已清空。
4. 用长转写验证预览上限、两行省略、全文检索和分段跳转。模拟写入中断，确认预览与完整结果不会分属两次识别。
5. 验证属性更新不改变消息顺序或未读状态。逻辑删除后无法查到转写，迟到的任务不能写回，物理删除后无残留行。
