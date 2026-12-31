# ADR-09 已发送语音与音频的手动转写（SiliconFlow BYOK）

| 项目 | 内容 |
| --- | --- |
| 状态 | Proposed，测试版实施方案，尚未接入或实测 |
| 日期 | 2026-12-30 |
| 前置 | [ADR-03 附件租约](NO.03-message-attachment-cache-file-lease.md) · [ADR-05 转写持久化](NO.05-message-caption-asr-storage.md) · [ADR-06 消息交互](NO.06-message-actions-and-editing.md) · [ADR-07 实时转写预研](NO.07-streaming-transcription.md) |
| 接口依据 | [硅基流动创建语音转文本请求](https://api-docs.siliconflow.cn/docs/api/audio-transcriptions-post) |

## 1. 决策与目标

用户在手机上填入自己的硅基流动 API Key，选择一条已发送的语音或导入音频，明确同意上传后获取全文。重新识别成功才替换旧结果。未配置、离线或服务失败时仍可录音、发送、播放和阅读已有转写。

**本期采用整文件请求，一次返回全文。** 接口没有定义流式识别事件、分段时间戳或查询任务进度的协议。客户端可分块读取文件以控制内存，界面只显示「正在转写」。不模拟逐字输出，不按标点估算时间戳。

只接入中国站 `FunAudioLLM/SenseVoiceSmall`。不自动上传，不处理草稿、录制中的音频、视频或通用文件。不做切片、跨服务重试、网络探测、任务表或进程重启续传。测试目标是先验证真实录音的兼容性、识别质量、等待时间和用户对上传的预期。

## 2. 用户路径

### 配置

在 [AppSettingsRoute](../../app/src/main/kotlin/top/fseasy/imlog/features/settings/AppSettingsRoute.kt) 增加「语音转写」。显示服务商、模型、密钥状态和「填写 / 更换 / 清除」。提示「仅当你选择转写时，音频才会发送给硅基流动。用量和费用以你的账户为准。」不承诺免费。保存只校验本地输入，不发测试请求，不把「已配置」显示为「验证成功」。

### 详情

沿用 [PlaybackDetailBottomSheet](../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/messagepresentation/playback/PlaybackDetailBottomSheet.kt)，在播放控件下、转写正文前放置操作。仅对当前用户的 Voice、Audio 开放。时间线菜单「查看转写」仍只负责打开详情。视频复用转写阅读组件，不传入生成操作。

| 条件 | 用户看到的内容和可执行操作 |
| --- | --- |
| 附件尚未持久化 | 「音频保存后可转写」。详情更新后自动恢复入口，仍需点击 |
| 正式结果加载中或读取失败 | 等待读取或「重试读取」。避免在未知是否有旧值时发起覆盖 |
| 未配置 Key | 「配置硅基流动 API Key」，复用设置中的输入对话框。保存后回到详情，由用户另行发起 |
| 无正式结果 / 已有结果 | 「转写」/「重新转写」。已有全文可继续阅读、选择和定位 |
| 本条正在处理 | 显示「正在转写…」，禁止重复提交，播放和关闭照常 |
| 其他消息正在处理 | 「另一条音频正在转写」，完成后恢复按钮，不排队 |
| 本次失败 | 在操作区显示原因和对应操作。全文区仍由数据库驱动 |

每次点击转写先确认「将完整音频上传至硅基流动，使用你的 API Key，可能产生费用。关闭详情后仍会继续。」重新转写时追加「成功后将替换现有全文和分段定位。」按钮为「取消」「上传并转写」。取消确认不读取文件、不联网。确认框绑定消息 ID，切换目标或进程重建后不自动确认。

本期没有独立删除转写或中止已提交请求的按钮。清除 Key 只影响后续请求，不能撤回已上传的数据，也不删除本地全文。操作文案和错误提示提供中英文资源。

## 3. 组件与边界

```text
PlaybackDetailBottomSheet → MessageSession → TranscriptionCoordinator
                                          ├─ MessageRepository（校验、最终写入）
                                          ├─ LeasedAttachmentFileResolver（读取来源）
                                          └─ TranscriptionService
                                               └─ SiliconFlowTranscriptionService
                                                    ├─ SiliconFlowKeyStore
                                                    └─ HTTPS multipart
MessageRepository.observeTranscript → TranscriptState → TranscriptSection
```

- [MessageSession](../../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/messagepresentation/MessageSession.kt) 转发确认事件，按当前消息 ID 映射任务状态。保持现有 `TranscriptState` 专管正式结果读取。禁止从订阅、重组、播放、发送完成或附件保存回调启动上传。
- 在共享领域层定义一个挂起端口 `TranscriptionService.transcribe(source: AudioSource): AsrTranscript`。输入包含实际音频格式、字节数、时长与仅在调用期间有效的顺序读取能力。复用项目路径与存储抽象，Android 文件描述符、URI、HTTP 类型和凭据留在适配层。返回完整结果或抛出可分类的转写错误，协程取消原样传播。
- 应用级单例 `TranscriptionCoordinator` 持有唯一任务及其只读状态流。负责准入、附件生命周期、调用服务和保存。通过 Hilt 注入服务实现与应用协程作用域。服务不接触消息库，界面不拼请求，仓库不依赖网络。
- 供应商限制、认证、请求构造、响应解析和错误映射归硅基流动适配器。系统密钥存储和文件读取放在 Android 侧。首版只绑定一个实现，不预建提供商注册表。

### 任务生命周期

全应用一次只处理一条，避免并行扣费和多份大文件占用。状态为 `Idle | Running(messageId) | Failed(messageId, reason)`。失败仅保留最近一次，下一次获准启动时清除。无成功结果副本或额外的忙碌标志。

1. 确认时以原子操作从非运行态进入 Running，先占位再启动工作。拒绝重复确认和并发提交。启动前重新查当前话题下的消息、发送者、类型和持久化状态，失效则结束。
2. 在应用作用域执行，关闭详情、切换话题、旋转不重发。退后台允许已发请求在进程存活期间完成，不保证后台执行。A 的失败只在 A 展示，B 只感知忙碌。进程终止后只恢复已提交结果。
3. 从取得读取权到请求结束用 `try/finally` 释放资源。取消时中止底层请求，等读取停止后释放。提交前检查取消，运行权保留至事务和清理结束。成功或取消回 Idle，失败进入 Failed。禁止旧任务清理覆盖新任务状态。
4. 只有非空白全文调用一次 [saveTranscript](../../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/MessageRepositoryImpl.kt)。沿用事务更新前 200 个 Unicode 码点的预览和完整记录。返回 false 视为未保存，异常依赖事务回滚。消息删除后由现有 SQL 条件阻止写回。提交期间进程中断，以数据库事务结果为准。
5. 界面持续订阅 `observeTranscript`，不先清空旧值，不依赖收到下一次流事件判定事务成功（新旧全文可能相同）。Caption 仍优先，检索沿用 ADR-05。未来若开放删除转写或替换音频，必须先将这些操作与最终提交按消息串行化，避免旧请求恢复已删除内容。

## 4. 文件与协议

### 文件准备

通过 [LeasedAttachmentFileResolver](../../app/src/main/kotlin/top/fseasy/imlog/domain/port/storage/LeasedAttachmentFileResolver.kt) 的 `acquireMessageAttachment` 配合 `getAttachmentFileWithMimeType` 重新解析，检查返回值的 `isPersisted`。即使播放器已取得缓存租约也不复用。若仍是临时文件，立即释放并提示等待保存。这样不会与录音转封装争用临时 AAC，也不会为转写额外复制整份录音。

持久化来源可能是 SAF。用存储层打开只读流，在 IO 调度器获取大小和时长，缺失时尝试从文件描述符或媒体元数据补齐。无法可靠确定、文件为空、丢失或权限失效时停止并提示。按实际容器和 MIME 选择通用上传名，不信任用户改过的显示名。读取时再次限制字节数，长度变化或读取异常中止请求，禁止截断后当作完整音频提交。

首轮联调覆盖导入 MP3、应用录音 M4A 和[转封装失败后保留的 ADTS AAC](../../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/sendattachment/pipeline/step/RemuxAdtsVoiceToM4aStep.kt)。官方请求示例使用 MP3，未列出完整容器兼容表。**以真机验证通过的格式作为首版允许列表，正常录音 M4A 必须跑通才算达成目标。** 若 M4A 被拒，先确认容器、编码和 MIME，再单独决定转换方案。未验证格式提示暂不支持，不改扩展名冒充 MP3。

### HTTP 契约

| 项目 | 约定 |
| --- | --- |
| 请求 | `POST https://api.siliconflow.cn/v1/audio/transcriptions`，Android 主清单显式声明 `INTERNET` |
| 认证 | `Authorization: Bearer <用户密钥>`，固定 HTTPS 主机，禁止重定向和自动重放 |
| 请求体 | `multipart/form-data`，由 HTTP 客户端生成 boundary。文本字段 `model=FunAudioLLM/SenseVoiceSmall`，二进制字段 `file`，如 `audio.m4a`、`audio/mp4` |
| 上限 | 官方规定单文件不超过 1 小时且不超过 50 MB。客户端按 3,600,000 ms 和 50,000,000 字节（十进制保守值）预检，等于上限允许 |
| 超时 | 测试版初值为连接 10 秒、整次请求 5 分钟。按实测调整，超时不自动重试 |
| 成功 | HTTP 200 且 JSON 为例示的 `{"text":"今天天气很好。"}` 结构。忽略未知字段，取字符串 `text` 去首尾空白，构造 `AsrTranscript(fullText, emptyList())` |

只发送音频文件和模型字段。不附加原文件名、话题、消息 ID、Caption、旧转写或设备信息。音频文件本身可能含嵌入式元数据，本期原样上传。无需公开下载链接或 Base64 编码。

### 失败与重试

| 失败 | 处理 |
| --- | --- |
| 缺少密钥、无法解密、401 | 引导重新配置，不自动清除原配置 |
| 403 / 404 | 分别提示检查账户权限 / 服务或模型不可用 |
| 时长、大小超限或 413 | 提示单文件限制，不拆分上传 |
| 400、格式不支持、文件不可读 | 提示检查文件或请求，区分本地读取失败和服务拒绝 |
| 429、5xx、断网、超时 | 提示稍后手动重试。超时可能已产生用量 |
| 200 但全文空白 | 提示未识别到语音，不修改旧结果 |
| 非 JSON、缺少 text、字段类型错误或其他非预期响应 | 提示服务返回异常，不展示原始响应 |
| 本地提交失败 | 提示「转写未保存」。重新转写会再次上传并可能计费；先重新读取本地结果 |

手动重试上传仍走确认步骤。正式结果读取失败只重新订阅，永不触发网络。不会因错误、代理变化或超时把同一文件改发到另一家服务。

## 5. 凭据与隐私

测试版采用设备本地 BYOK。输入框遮挡显示，去除首尾空白，拒绝空值及换行等控制字符，不限制固定前缀。已保存密钥不回填明文。输入只驻留当前编辑会话，不写入 SavedStateHandle、可恢复 UI 状态、构建配置或仓库。

Android 端用 [Android Keystore](https://developer.android.com/privacy-and-security/keystore) 保存不可导出的 AES 密钥，以 [AES-GCM](https://developer.android.com/privacy-and-security/cryptography) 和每次新生成的随机 IV 加密 API Key。密文、IV 和格式版本原子写入应用私有的 [`noBackupFilesDir`](https://developer.android.com/identity/data/autobackup)。替换失败保留旧值，清除时删除凭据并刷新配置状态。密钥失效或密文不可读时要求重新输入。设备端加密只保护静态存储，运行时应用仍需读取用户凭据。

禁用请求和响应正文日志，授权头不得出现在网络日志、异常或崩溃上报中。调试仅记录状态码、耗时、大小区间和必要时的服务端追踪 ID。测试使用专用账户和无隐私样本，默认自动化测试不访问真实服务。

## 6. 后续扩展

| 变化 | 扩展方式 |
| --- | --- |
| imlog 自有后端 | 增加同一端口的后端实现，用 imlog 会话认证，供应商密钥只在服务端。若后端异步处理，由适配器等待最终结果。跨进程恢复另行设计 |
| BYOK 与后端并存 | 用户显式选择上传目的地，确认时固定本次服务，配置变化只影响下一次任务。两套凭据隔离，绝不把 BYOK 密钥转交后端 |
| 多供应商直连 | 先确定用户授权的候选范围、格式、成本和优先级。若引入探测，只对已授权目的地做不带音频和密钥的连通性检查。可达不代表鉴权成功或有额度，不按语言或 IP 推断授权 |
| 真正的流式识别 | 按 ADR-07 增加内存事件通道，区分句末与整次完成。继续复用最终结果事务。录音草稿另定身份和生命周期 |

## 7. 验收清单

- [ ] 用假服务和可控挂起点验证重复点击、两个消息竞争、旋转、关闭后重开、取消及失败后重试。每次确认最多一次上传、一次最终保存，所有路径释放读取资源。
- [ ] 用本地模拟 HTTP 服务核对地址路径、认证、字段名、二进制内容、通用文件名、禁止跳转和重放。覆盖上限前后、未知大小、流中断、超时、错误码、空白和畸形 JSON。
- [ ] 以已有带分段结果重新识别。失败保留全文、分段及预览，成功替换并移除旧定位。验证同文重识别、事务回滚、请求途中删除消息、Caption 优先和全文检索。
- [ ] 真机验证配置、更换、清除、重启、解密失败、备份排除与日志脱敏。未确认、只播放、只查看、仅重试读取时均无上传。
- [ ] 使用专用 Key 分别跑通短中文录音、中英混说、静音、较长音频及 SAF 导入。记录容器、编码、时长、字节数、耗时和结果，确认 M4A、AAC、MP3 的实际支持范围。检查断网、切后台和进程终止后无自动补传。
