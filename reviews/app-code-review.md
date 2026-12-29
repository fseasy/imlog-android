# Imlog Android 代码审查与修复清单

审查基线为 [141b996](https://github.com/fseasy/imlog-android/commit/141b996b03fc4a8fdd963afbad675d0fd614b075)。共 44 项，沿用原审查编号 R01–R44。本文按处理优先级排列，**进度以 GitHub 汇总 Issue 中的复选框为准**。文档保留审查时的快照，不自动同步。

本批已修复 R01、R03、R04、R06、R10、R17、R28、R36，R44 部分完成。R08、R09 已按开发数据范围接受风险并关闭。R29 已接受文本和引用草稿的保存风险并关闭。勾选表示已处理，真机验收情况见各项说明。Debug 单元测试共 32 项，全部通过，其中 16 项覆盖持久化和语音草稿。

P0 项已全部处理。R10 仍待真机验证进程重启后的草稿恢复和内部录音打开。补齐 R02 归档入口后，与 R01 一起验收。每项完成后，在对应 Issue 勾选并附上修复提交或验证结果。

## 按模块跟踪

下表统计审查时的原始优先级，包含已修复及已关闭项。

| GitHub 汇总 Issue | P0 | P1 | P2 | P3 | 合计 |
| --- | ---: | ---: | ---: | ---: | ---: |
| [#61 存储与迁移](https://github.com/fseasy/imlog-android/issues/61) | 2 | 1 | 4 | 0 | 7 |
| [#62 输入与录音](https://github.com/fseasy/imlog-android/issues/62) | 1 | 3 | 0 | 0 | 4 |
| [#63 话题与首页](https://github.com/fseasy/imlog-android/issues/63) | 1 | 4 | 3 | 1 | 9 |
| [#64 附件与后台任务](https://github.com/fseasy/imlog-android/issues/64) | 0 | 4 | 2 | 0 | 6 |
| [#65 消息与时间线](https://github.com/fseasy/imlog-android/issues/65) | 0 | 1 | 5 | 1 | 7 |
| [#66 媒体播放](https://github.com/fseasy/imlog-android/issues/66) | 0 | 1 | 4 | 1 | 6 |
| [#67 工程质量与统计](https://github.com/fseasy/imlog-android/issues/67) | 0 | 1 | 1 | 3 | 5 |
| **合计** | 4 | 15 | 19 | 6 | **44** |

## 范围与证据

- 覆盖应用主要业务调用链、SQLDelight 查询与迁移、Manifest 及现有测试。以静态审查为主，未执行完整 Gradle 测试或 Android 真机测试。
- R04 在内存 SQLite 中复现，R18 在相同环境测量。其余性能判断需结合目标设备验证，协程时序、进程中断及 SAF Provider 行为按风险列出。验收栏描述建议执行的测试。
- 优先级综合考虑数据损失、功能阻塞和恢复难度。P0 优先阻断数据风险，P1 修复业务与恢复路径，P2 改善性能及交互，P3 处理低风险优化和待确认事项。
- 本地链接指向当前工作区，行号以审查基线为准。GitHub Issue 中的代码链接固定到该提交。

## P0 · 数据安全与记录可访问性（原 4 项，剩余 0 项）

### [#62 输入与录音](https://github.com/fseasy/imlog-android/issues/62)

- [x] **R10 · P0 语音草稿保存失败后仍清理旧录音**
  - 已修复　[47102f3](https://github.com/fseasy/imlog-android/commit/47102f325abb8254090266312294c05077cdc493) 仅在确认草稿写入成功后清理旧片段。发送时在同一事务中创建消息并清除匹配的草稿。保存失败时回退并尝试备份新录音，备份失败时可从提示临时打开内部原件。
  - 已验证　[持久化测试](../app/src/test/kotlin/top/fseasy/imlog/common/PersistedStateStoreTest.kt) 和[语音测试](../app/src/test/kotlin/top/fseasy/imlog/features/home/conversation/composer2/voice/VoicePersistenceTest.kt) 覆盖写入异常、零行更新、延迟保存、事务回滚及备份失败时保留原件。尚未真机验证。
  - 位置　[StateFlowPersistedStore.kt:69](../app/src/main/kotlin/top/fseasy/imlog/common/StateFlowPersistedStore.kt#L69) · [VoiceDraftUseCase.kt:157](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/VoiceDraftUseCase.kt#L157) · [VoiceComposerStateHolder.kt:76](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/composer2/voice/VoiceComposerStateHolder.kt#L76) · [VoiceComposerStateHolder.kt:465](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/composer2/voice/VoiceComposerStateHolder.kt#L465) · [VoiceComposerStateHolder.kt:573](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/composer2/voice/VoiceComposerStateHolder.kt#L573)
  - 影响　持久化异常只记日志，Boolean 返回值也会被 Unit 回调丢弃。追加录音合并后，数据库可能仍指向已删除的旧文件。
  - 建议　为文件交接提供必须确认成功的保存接口。检查影响行数，仅在提交成功后更新持久化基准并清理旧录音。
  - 验收　合并 A 和 B 生成 C 后，让数据库分别抛异常和返回 false。重启后至少能恢复原草稿，旧文件仍在。

### [#63 话题与首页](https://github.com/fseasy/imlog-android/issues/63)

- [x] **R01 · P0 归档开关读取了错误字段**
  - 已修复　[292b02d](https://github.com/fseasy/imlog-android/commit/292b02db46bbccf86b92470eec40520e5295a122) 开关读取 topic.archived。归档列表入口由 R02 跟踪，仍待真机验收。
  - 位置　[TopicSettingsUiModel.kt:70](../app/src/main/kotlin/top/fseasy/imlog/features/home/topicsettings/TopicSettingsUiModel.kt#L70) · [Topic.kt:97](../app/src/main/kotlin/top/fseasy/imlog/domain/model/Topic.kt#L97) · [TopicRepositoryImpl.kt:369](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/TopicRepositoryImpl.kt#L369) · [TopicRepositoryImpl.kt:372](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/TopicRepositoryImpl.kt#L372) · [TopicSettingsViewModel.kt:258](../app/src/main/kotlin/top/fseasy/imlog/features/home/topicsettings/TopicSettingsViewModel.kt#L258)
  - 影响　数据库写入 topics.archived，界面却读取默认值为 false 的 preference.isArchived。再次点击时仍会请求归档，无法取消。
  - 建议　界面改读 topic.archived，核对用途后移除重复的偏好字段。与 R02 一起验收。
  - 验收　归档后开关为开，再次点击能取消。重进页面后状态与数据库一致。

## P1 · 业务正确性与失败恢复（15 项）

### [#61 存储与迁移](https://github.com/fseasy/imlog-android/issues/61)

- [x] **R17 · P1 迁移可能一直显示 Running**
  - 修复　迁移和附件共用调度器并等待入队结果。迁移按用户恢复活跃任务，跟踪 WorkInfo 和进度，前台初始化失败、任务取消或记录丢失后可重试。重试复用活跃任务。
  - 验证　[MigrationWorkTest](../app/src/test/kotlin/top/fseasy/imlog/worker/MigrationWorkTest.kt) 6 项通过。仍需真机验证前台服务、进程重启和重试成功后的页面跳转，见 [ADB 故障注入指南](../skills/adb-fault-injection.md)。
  - 位置　[AndroidStorageDataMigrationRunner.kt:42](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/AndroidStorageDataMigrationRunner.kt#L42) · [AndroidStorageDataMigrationRunner.kt:49](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/AndroidStorageDataMigrationRunner.kt#L49) · [MigrateLegacyDataWorker.kt:37](../app/src/main/kotlin/top/fseasy/imlog/worker/MigrateLegacyDataWorker.kt#L37) · [MigrationRoute.kt:90](../app/src/main/kotlin/top/fseasy/imlog/features/appinit/migration/MigrationRoute.kt#L90) · [MigrationRoute.kt:111](../app/src/main/kotlin/top/fseasy/imlog/features/appinit/migration/MigrationRoute.kt#L111)
  - 影响　入队前已标记 Running，前台初始化失败可能绕过 Runner，重试又因 Running 直接返回，用户可能卡在启动界面。
  - 建议　处理入队及前台初始化异常，结合 WorkInfo 校准状态，恢复时检查是否确有活跃任务。
  - 验收　模拟入队拒绝、前台初始化失败和 Worker 取消，页面可重试，成功后可进入应用。

### [#62 输入与录音](https://github.com/fseasy/imlog-android/issues/62)

- [x] **R06 · P1 语音转封装事务存在部分提交风险**
  - 位置　[MessageRepositoryImpl.kt:249](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/MessageRepositoryImpl.kt#L249) · [SqlDelightRunner.kt:32](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/database/SqlDelightRunner.kt#L32)
  - 修复　先更新任务缓存路径。任务不存在时直接返回 false，消息元数据保持不变。
  - 审查依据　任务的 message_id 外键指向 messages.id，同一写事务内任务命中后，按主键更新消息必然命中。若外键保证失效或消息 UPDATE 增加过滤条件，需重新评估并在未命中时回滚。
  - 验证　Debug 单元测试通过。另用 SQLite 内存库按新顺序执行项目 SQL，验证任务缺失时消息不变、正常时两表同步更新、消息级联删除后返回 false。

- [x] **R28 · P1 基础草稿读取失败导致输入区无法完成初始化**
  - 位置　[ComposerCoordinator.kt:117](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/composer2/ComposerCoordinator.kt#L117) · [CoroutineExt.kt:19](../app/src/main/kotlin/top/fseasy/imlog/common/CoroutineExt.kt#L19) · [SimpleComposerUiStateHolder.kt:64](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/composer2/simplestyle/SimpleComposerUiStateHolder.kt#L64)
  - 修复　Coordinator 统一管理基础草稿的 Loading、Ready、Failed 状态，仅 Ready 允许发送。读取仅对瞬时数据库异常自动重试，最多尝试 3 次。最终失败时输入区显示错误提示，禁止输入和发送，不初始化空草稿或清库。重新进入会话时再读。
  - 验证　单元测试覆盖初始化完成前保持 Loading、读取失败后不初始化、重新初始化恢复文本和引用、无草稿正常初始化、取消不报错。错误态展示和交互待真机验证。

### [#63 话题与首页](https://github.com/fseasy/imlog-android/issues/63)

- [ ] **R02 · P1 归档后缺少重新访问入口**
  - 位置　[TopicSelect.sq:53](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/TopicSelect.sq#L53) · [TopicSettingsRoute.kt:237](../app/src/main/kotlin/top/fseasy/imlog/features/home/topicsettings/TopicSettingsRoute.kt#L237) · [MainNavHost.kt:47](../app/src/main/kotlin/top/fseasy/imlog/navigation/MainNavHost.kt#L47)
  - 影响　首页只显示未归档 Topic，当前导航中未找到归档列表。退出后用户可能无法再次打开已有记录。
  - 建议　增加归档列表或首页筛选及恢复操作。功能未就绪时可暂时隐藏归档入口。
  - 验收　归档唯一的 Topic，重启后可在界面中找到、取消归档并查看原消息。

- [ ] **R05 · P1 数据库影响零行时仍按成功处理**
  - 位置　[DeleteTopicUseCase.kt:17](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/topic/DeleteTopicUseCase.kt#L17) · [UpdateTopicAvatarUseCase.kt:34](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/topic/UpdateTopicAvatarUseCase.kt#L34) · [UpdateTopicAvatarUseCase.kt:77](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/topic/UpdateTopicAvatarUseCase.kt#L77) · [TopicRepositoryImpl.kt:263](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/TopicRepositoryImpl.kt#L263) · [TopicSettingsViewModel.kt:117](../app/src/main/kotlin/top/fseasy/imlog/features/home/topicsettings/TopicSettingsViewModel.kt#L117) · [TopicSettingsViewModel.kt:138](../app/src/main/kotlin/top/fseasy/imlog/features/home/topicsettings/TopicSettingsViewModel.kt#L138) · [TopicSettingsViewModel.kt:243](../app/src/main/kotlin/top/fseasy/imlog/features/home/topicsettings/TopicSettingsViewModel.kt#L243) · [TopicSettingsViewModel.kt:262](../app/src/main/kotlin/top/fseasy/imlog/features/home/topicsettings/TopicSettingsViewModel.kt#L262) · [TopicSettingsViewModel.kt:284](../app/src/main/kotlin/top/fseasy/imlog/features/home/topicsettings/TopicSettingsViewModel.kt#L284) · [HomeTopicListViewModel.kt:65](../app/src/main/kotlin/top/fseasy/imlog/features/home/main/HomeTopicListViewModel.kt#L65) · [AndroidStorageDataMigrationRunner.kt:84](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/AndroidStorageDataMigrationRunner.kt#L84)
  - 影响　操作返回 false 也会进入 onSuccess。删除或换头像时可能误删仍被引用的文件，设置页也可能错误返回首页。
  - 建议　明确每种操作对零行更新的约定。必须成功的写入返回明确失败或抛业务异常。确认提交后才清理文件、导航或推进版本。
  - 验收　让各 Repository 返回 false，确认旧头像保留、没有成功导航，失败可见。单独验证允许幂等的操作。

- [ ] **R11 · P1 头像更新取消时可能删掉已提交文件**
  - 位置　[UpdateTopicAvatarUseCase.kt:76](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/topic/UpdateTopicAvatarUseCase.kt#L76) · [TopicSettingsViewModel.kt:157](../app/src/main/kotlin/top/fseasy/imlog/features/home/topicsettings/TopicSettingsViewModel.kt#L157) · [TopicSettingsViewModel.kt:181](../app/src/main/kotlin/top/fseasy/imlog/features/home/topicsettings/TopicSettingsViewModel.kt#L181) · [ProvisionalFiles.kt:1](../app/src/main/kotlin/top/fseasy/imlog/domain/repository/ProvisionalFiles.kt#L1)
  - 影响　数据库已提交、协程切回调用方时取消，异常分支可能删除数据库刚引用的新头像。此项依赖协程时序。
  - 建议　复用临时文件提交机制，保护提交与所有权切换。结果不确定时重新查引用，再决定清理。
  - 验收　在数据库提交前后分别取消任务，确认当前头像路径可读，未引用文件最终回收。

- [x] **R03 · P1 Topic Settings 使用了 Conversation 路由类型**
  - 已修复　[08b5d8f](https://github.com/fseasy/imlog-android/commit/08b5d8f76ff4f1ecd96b2759c8be4b4cd69d3965) 设置页使用自身的路由类型，已编译通过，未做真机导航验证。
  - 位置　[MainNavHost.kt:70](../app/src/main/kotlin/top/fseasy/imlog/navigation/MainNavHost.kt#L70) · [MainNavHost.kt:119](../app/src/main/kotlin/top/fseasy/imlog/navigation/MainNavHost.kt#L119)
  - 影响　两个路由当前都有 topicId，可能掩盖类型错误。任一参数结构变化后可能解析失败。
  - 建议　改用 toRoute<MainScreen.TopicSettings>()，保持注册类型与解析类型一致。
  - 验收　分别从首页和会话进入设置，验证参数及状态恢复。

### [#64 附件与后台任务](https://github.com/fseasy/imlog-android/issues/64)

- [ ] **R13 · P1 附件入库到后台任务入队之间缺少恢复机制**
  - 位置　[SendPickedAttachmentUseCase.kt:103](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/sendattachment/SendPickedAttachmentUseCase.kt#L103) · [SendPickedAttachmentUseCase.kt:123](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/sendattachment/SendPickedAttachmentUseCase.kt#L123) · [SendPickedAttachmentUseCase.kt:213](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/sendattachment/SendPickedAttachmentUseCase.kt#L213) · [InitializeAttachmentMessagesUseCase.kt:61](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/sendattachment/ingestion/InitializeAttachmentMessagesUseCase.kt#L61) · [AndroidBackgroundTaskRunner.kt:27](../app/src/main/kotlin/top/fseasy/imlog/worker/AndroidBackgroundTaskRunner.kt#L27)
  - 影响　消息已提交但应用进程在复制或入队前退出时，任务记录存在，Worker 可能从未创建。
  - 建议　启动时核对未完成记录、缓存和唯一任务。缓存完整就补调度，只有外部 URI 时检查可读性，无法恢复则提示重选。
  - 验收　分别在入库后、复制中、入队前终止进程，重启后能完成或明确失败，且不重复生成附件。

- [ ] **R14 · P1 未等待 WorkManager 入队结果**
  - 位置　[AndroidBackgroundTaskRunner.kt:27](../app/src/main/kotlin/top/fseasy/imlog/worker/AndroidBackgroundTaskRunner.kt#L27) · [AndroidBackgroundTaskRunner.kt:43](../app/src/main/kotlin/top/fseasy/imlog/worker/AndroidBackgroundTaskRunner.kt#L43) · [ScheduleBackgroundTaskUseCase.kt:23](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/sendattachment/ingestion/ScheduleBackgroundTaskUseCase.kt#L23)
  - 影响　enqueueUniqueWork 返回后仍可能异步失败，外围异常处理可能漏掉失败，影响附件及迁移。
  - 建议　等待入队 Operation 完成，传播错误并更新状态。保留 R13 的启动补偿。
  - 验收　用异步失败的 Operation 验证调用方收到失败，重试只创建一个有效任务。

- [ ] **R15 · P1 附件失败状态未传递到时间线**
  - 位置　[MessagePaging.sq:34](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/MessagePaging.sq#L34) · [PagedMessageEntityMapper.kt:23](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/entitymapper/PagedMessageEntityMapper.kt#L23) · [ConversationViewModel.kt:202](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/ConversationViewModel.kt#L202)
  - 影响　SQL 已读取错误阶段及可重试标记，映射时丢弃。打开失败文件仍可能只提示处理中。
  - 建议　将处理中、可用、失败映射到界面。按错误类型提供重试、重新选取或移除操作。
  - 验收　让共享存储写入失败并耗尽重试，重启后仍显示失败，重试成功后清除错误。

- [ ] **R16 · P1 损坏的附件任务被判为成功**
  - 位置　[MessageRepositoryImpl.kt:338](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/MessageRepositoryImpl.kt#L338) · [ProcessAttachmentUseCase.kt:31](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/sendattachment/ProcessAttachmentUseCase.kt#L31) · [ProcessAttachmentUseCase.kt:45](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/sendattachment/ProcessAttachmentUseCase.kt#L45)
  - 影响　缺文件名、类型不符和查无任务都返回 null，Worker 会把异常数据当成任务已结束。
  - 建议　区分不存在、有效和损坏。仅对确已删除或完成的任务安全结束，对损坏记录写入失败原因。
  - 验收　分别构造缺失任务、空文件名、类型错误，确认只有缺失任务按幂等成功处理。

### [#65 消息与时间线](https://github.com/fseasy/imlog-android/issues/65)

- [x] **R04 · P1 逻辑删除后仍能读出历史引用内容**
  - 已修复　[ed13406](https://github.com/fseasy/imlog-android/commit/ed134067130d42e36946c5fb99e0cd0f6221c80e) 仅关联未删除的原消息。内存 SQLite 已验证正常引用、软删除、物理删除和无引用四种情况。
  - 位置　[MessagePaging.sq:44](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/MessagePaging.sq#L44) · [Message.sq:125](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/Message.sq#L125) · [Message.sq:185](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/Message.sq#L185) · [PagedMessageEntityMapper.kt:32](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/entitymapper/PagedMessageEntityMapper.kt#L32)
  - 影响　已用内存 SQLite 复现。分页 JOIN 仍返回已删除原文，而输入框过滤已删除消息。当前未找到接通的单条删除 UI。
  - 建议　在引用表 LEFT JOIN 的 ON 中增加 quoted_messages.is_deleted = 0，保留回复行及原引用 ID。
  - 验收　B 引用 A，软删除 A 后仍可看到 B，引用显示已删除，正文和缩略图均不可见。

### [#66 媒体播放](https://github.com/fseasy/imlog-android/issues/66)

- [ ] **R33 · P1 音频提取出时长后未回填数据库**
  - 位置　[AudioWaveformExtractor.kt:7](../app/src/main/kotlin/top/fseasy/imlog/domain/port/audio/AudioWaveformExtractor.kt#L7) · [ExtractWaveformStep.kt:26](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/sendattachment/pipeline/step/ExtractWaveformStep.kt#L26) · [ExtractWaveformStep.kt:42](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/sendattachment/pipeline/step/ExtractWaveformStep.kt#L42) · [MessageRepositoryImpl.kt:99](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/MessageRepositoryImpl.kt#L99)
  - 影响　元数据探测失败但解码得到有效时长时，当前只保存波形。播放查询遇到空时长直接返回 null。
  - 建议　音频时长缺失时回填可靠的正时长。视频优先采用容器时长。评估允许播放器在时长未知时加载。
  - 验收　输入缺少索引时长但可正常解码的音频，确认保存后能播放和拖动。

### [#67 工程质量与统计](https://github.com/fseasy/imlog-android/issues/67)

- [ ] **R42 · P1 关键失败路径缺少自动化测试**
  - 位置　[Migrate2To4Test.kt:1](../app/src/test/kotlin/top/fseasy/imlog/data/commonmain/database/migration/Migrate2To4Test.kt#L1) · [LegacyTreeIndexTest.kt:1](../app/src/test/kotlin/top/fseasy/imlog/data/storage/migration/LegacyTreeIndexTest.kt#L1)
  - 影响　本轮仅发现两个受版本控制的测试文件，主要覆盖迁移。文件交接、协程取消和后台恢复容易回归。
  - 建议　优先为 R10、R05、R06、R13 补故障注入测试。用 Fake Repository 和可控调度器覆盖取消时序，用 Android 测试验证附件处理中的 Provider 行为。
  - 验收　每个已修复的高风险问题都有修复前能复现、修复后能通过的用例。

## P2 · 性能、资源管理与交互（19 项）

### [#61 存储与迁移](https://github.com/fseasy/imlog-android/issues/61)

- [ ] **R12 · P2 删除 Topic 后缺少关联文件回收**
  - 位置　[DeleteTopicUseCase.kt:17](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/topic/DeleteTopicUseCase.kt#L17) · [Message.sq:14](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/Message.sq#L14) · [Message.sq:74](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/Message.sq#L74) · [FileLeaseManager.kt:94](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/storage/FileLeaseManager.kt#L94)
  - 影响　级联删除数据库记录后，内部缩略图、草稿和未完成缓存可能失去引用。注释提到的启动清理未找到实现。
  - 建议　先确定共享原件保留策略。仅对应用受管文件记录回收计划，提交后复查引用、租约和保留期。
  - 验收　删除包含播放中附件的 Topic，确认在用文件直到释放才回收，其他 Topic 引用和用户原件不受影响。

- [ ] **R26 · P2 存储迁移同时保留多份全量集合**
  - 位置　[Migration1To2FlattenStorageLayout.kt:62](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/Migration1To2FlattenStorageLayout.kt#L62) · [Migration1To2FlattenStorageLayout.kt:69](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/Migration1To2FlattenStorageLayout.kt#L69) · [Migration1To2FlattenStorageLayout.kt:81](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/Migration1To2FlattenStorageLayout.kt#L81) · [Migration1To2FlattenStorageLayout.kt:166](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/Migration1To2FlattenStorageLayout.kt#L166) · [Migration1To2FlattenStorageLayout.kt:227](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/Migration1To2FlattenStorageLayout.kt#L227) · [AfterVersion2Migration.kt:47](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/migration/database/AfterVersion2Migration.kt#L47)
  - 影响　全量读取后又去重、分组和建索引，大量附件可能抬高内存峰值。逐条写库增加调度开销。
  - 建议　按稳定键分批或按目录处理，保留跨批同路径去重与重名匹配语义。短事务批量更新，及时释放缓存。
  - 验收　大数据集记录峰值内存与耗时，覆盖跨批重复路径、重名文件和中断续跑。

- [ ] **R39 · P2 旧版数据库升级会丢弃任务和草稿**
  - 位置　[2.sqm:27](../app/src/main/sqldelight/migrations/2.sqm#L27) · [2.sqm:51](../app/src/main/sqldelight/migrations/2.sqm#L51) · [Migrate2To4Test.kt:1](../app/src/test/kotlin/top/fseasy/imlog/data/commonmain/database/migration/Migrate2To4Test.kt#L1)
  - 影响　历史迁移明确跳过旧任务和草稿。实际影响取决于是否有需要保留数据的旧版本用户。
  - 建议　明确兼容基线。需要支持时提供可行的升级或恢复路径，已发布迁移应先评估兼容性。
  - 验收　用带未完成任务和草稿的旧库验证支持的升级路径，记录已丢弃且无法恢复的数据范围。

- [ ] **R41 · P2 系统备份与共享附件恢复策略待明确**
  - 位置　[AndroidManifest.xml:16](../app/src/main/AndroidManifest.xml#L16) · [AndroidStorageDataMigrationRunner.kt:74](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/AndroidStorageDataMigrationRunner.kt#L74)
  - 影响　allowBackup 已开启。数据库、缓存与 SAF 授权生命周期不同，恢复后可能有失效路径。实际范围取决于设备与备份配置。
  - 建议　确定备份范围、临时文件排除规则及重新授权流程，恢复后核对引用完整性。
  - 验收　在测试设备恢复数据，模拟根目录未授权或附件缺失，验证提示与重新关联。

### [#63 话题与首页](https://github.com/fseasy/imlog-android/issues/63)

- [ ] **R22 · P2 首页读取完整语音草稿只为判空**
  - 位置　[TopicSelect.sq:29](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/TopicSelect.sq#L29) · [TopicRepositoryImpl.kt:423](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/TopicRepositoryImpl.kt#L423)
  - 影响　首页只需要判断是否存在语音草稿，完整 JSON 包含路径和波形，增加读取与映射成本。
  - 建议　SQL 投影改为 draft_voice_content IS NOT NULL，直接映射布尔值。
  - 验收　对比有无草稿的摘要及返回数据量，确认无需读取完整 JSON。

- [ ] **R23 · P2 首页摘要加载完整长文本**
  - 位置　[TopicSelect.sq:28](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/TopicSelect.sq#L28) · [TopicSelect.sq:31](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/TopicSelect.sq#L31) · [HomeUiModel.kt:85](../app/src/main/kotlin/top/fseasy/imlog/features/home/main/HomeUiModel.kt#L85)
  - 影响　长消息和长草稿整段进入内存后又做 trim，界面只显示短摘要。
  - 建议　使用有长度上限的摘要投影，保留阅读页完整正文，约定空白和换行规则。
  - 验收　用多篇长文、前导空白和多语言字符对比摘要、分配量及首屏时间。

- [ ] **R24 · P2 首页订阅可能重复计算所有 Topic 的最新消息**
  - 位置　[TopicSelect.sq:41](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/TopicSelect.sq#L41) · [TopicRepositoryImpl.kt:67](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/TopicRepositoryImpl.kt#L67)
  - 影响　当前最新消息查询有匹配索引。表变化时整表结果重新读取、排序及映射的成本仍需量化。
  - 建议　先做 R22、R23，再用 100、500、1000 个 Topic 测量。若仍明显耗时，评估维护最新有效消息引用。
  - 验收　记录单条消息变化触发的查询和映射耗时，验证删除最新消息后摘要正确回退。

### [#64 附件与后台任务](https://github.com/fseasy/imlog-android/issues/64)

- [ ] **R19 · P2 附件流水线第一步重复查询完整任务**
  - 位置　[ProcessAttachmentUseCase.kt:31](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/sendattachment/ProcessAttachmentUseCase.kt#L31) · [ProcessAttachmentUseCase.kt:45](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/sendattachment/ProcessAttachmentUseCase.kt#L45) · [AttachmentPipelineFactory.kt:22](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/sendattachment/pipeline/AttachmentPipelineFactory.kt#L22) · [MessageAttachmentProcessing.sq:21](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/MessageAttachmentProcessing.sq#L21)
  - 影响　视频成功路径的五个阶段加初始读取共查六次，重复读取路径、元数据和波形。
  - 建议　先复用初始快照。后续按阶段返回更新后的状态，在重试、取消和关键提交点重新校验。
  - 验收　统计各媒体类型的 SQL 次数，验证中途删除和重试仍安全。

- [ ] **R20 · P2 附件多次写库可能频繁触发时间线刷新**
  - 位置　[MessageRepositoryImpl.kt:229](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/MessageRepositoryImpl.kt#L229) · [MessageRepositoryImpl.kt:242](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/MessageRepositoryImpl.kt#L242) · [MessageRepositoryImpl.kt:275](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/MessageRepositoryImpl.kt#L275) · [MessageRepositoryImpl.kt:378](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/MessageRepositoryImpl.kt#L378) · [MessagePaging.sq:42](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/MessagePaging.sq#L42)
  - 影响　分页依赖消息表和任务表，批量发送时多个阶段的写入可能反复触发失效与加载。实际频率待测。
  - 建议　统计失效次数，合并可一起提交的字段，必要时区分内部状态和可见状态。事务内避免文件复制和解码。
  - 验收　批量发送相同附件，比对查询次数、刷新次数、掉帧和状态可见性。

### [#65 消息与时间线](https://github.com/fseasy/imlog-android/issues/65)

- [ ] **R18 · P2 OFFSET 深分页随历史记录增多而变慢**
  - 位置　[MessagePaging.sq:47](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/MessagePaging.sq#L47) · [Message.sq:58](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/Message.sq#L58) · [MessageRepositoryImpl.kt:52](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/repository/MessageRepositoryImpl.kt#L52)
  - 影响　内存 SQLite 实测同一 Topic 约 10 万条文本，每页 20 条，每档 8 次取中位数。OFFSET 0、10000、90000 分别约 0.059、1.677、14.917 ms。此结果不代表 Android 真机耗时。
  - 建议　在目标机复测。若深分页是瓶颈，沿用现有复合索引，按 (created_at, id) 做游标分页，并实现刷新锚点。
  - 验收　比较首页和深页耗时，覆盖相同时间戳、插入和删除，确认无重复或遗漏。

- [ ] **R30 · P2 引用跳转仅覆盖已加载的分页快照**
  - 位置　[MessageTimelineRoute.kt:178](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/timeline/MessageTimelineRoute.kt#L178) · [TimelineMessageItem.kt:188](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/timeline/item/TimelineMessageItem.kt#L188)
  - 影响　历史消息未加载时点击引用无反应，用户无法区分未加载和已删除。
  - 建议　先提供可见反馈，再按消息 ID 查排序键并围绕目标加载，定位后高亮。
  - 验收　分别点击当前页、远端历史页及已删除引用，确认定位或提示正确。

- [ ] **R31 · P2 分页失败缺少重试入口**
  - 位置　[MessageTimelineRoute.kt:173](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/timeline/MessageTimelineRoute.kt#L173) · [MessageTimelineRoute.kt:227](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/timeline/MessageTimelineRoute.kt#L227) · [MessageTimelineRoute.kt:333](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/timeline/MessageTimelineRoute.kt#L333)
  - 影响　首次读取错误可能出现空白，加载历史失败可能被误认为已到底。
  - 建议　分别处理 refresh 和历史加载的 Loading、Error 及结束状态，接入 retry。
  - 验收　首次和后续加载分别失败一次，验证重试后内容恢复、已有列表位置保留。

- [ ] **R32 · P2 快照头部变化可能触发错误滚动**
  - 位置　[MessageTimelineRoute.kt:144](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/timeline/MessageTimelineRoute.kt#L144)
  - 影响　当前快照首条记录的 key 改变也可能来自刷新或删除，阅读历史时可能被拉回底部。
  - 建议　区分主动发送、真正新增与普通刷新，结合排序键和阅读位置决定是否滚动。
  - 验收　浏览历史时刷新、删除和补 metadata 不跳动，主动发送按预期回到底部。

- [ ] **R38 · P2 未读判断与消息排序使用不同依据**
  - 位置　[TopicSelect.sq:20](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/TopicSelect.sq#L20) · [TopicSelect.sq:47](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/TopicSelect.sq#L47) · [Message.kt:20](../app/src/main/kotlin/top/fseasy/imlog/domain/model/message/Message.kt#L20) · [SendPickedAttachmentUseCase.kt:73](../app/src/main/kotlin/top/fseasy/imlog/domain/usecase/composer/sendattachment/SendPickedAttachmentUseCase.kt#L73)
  - 影响　未读比较 UUID，列表依据 created_at 和 id。批量附件时间在解析前指定，ID 在入库时生成，并发发送可能造成次序不一致。
  - 建议　统一已读游标与时间线排序语义，明确已读锚点删除后的行为。
  - 验收　交错发送文字和延迟解析的附件，覆盖同毫秒及已读锚点删除，检查未读标记。

### [#66 媒体播放](https://github.com/fseasy/imlog-android/issues/66)

- [ ] **R21 · P2 文件租约全局锁内执行 IO**
  - 位置　[FileLeaseManager.kt:56](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/storage/FileLeaseManager.kt#L56) · [FileLeaseManager.kt:73](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/storage/FileLeaseManager.kt#L73) · [FileLeaseManager.kt:105](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/storage/FileLeaseManager.kt#L105)
  - 影响　存在性检查及删除持有全局锁。一个慢文件操作可能阻塞其他文件的租约。
  - 建议　测量锁等待，必要时按路径分片，保证同一路径的申请、释放和删除仍串行。
  - 验收　人为延迟文件 A 的删除，测量 B 的申请耗时，验证同一文件多租约及重复释放。

- [ ] **R34 · P2 缓冲中点击暂停可能继续播放**
  - 位置　[ExoPlayerStateHolder.kt:69](../app/src/main/kotlin/top/fseasy/imlog/data/media/player/ExoPlayerStateHolder.kt#L69) · [ExoPlayerStateHolder.kt:275](../app/src/main/kotlin/top/fseasy/imlog/data/media/player/ExoPlayerStateHolder.kt#L275)
  - 影响　缓冲时 isPlaying 可为 false，而 playWhenReady 为 true，切换操作可能再次调用 play。
  - 建议　用播放意图判断暂停，单独处理结束和错误状态。
  - 验收　慢速加载时点击暂停，媒体准备完成后仍保持暂停。

- [ ] **R35 · P2 旧媒体加载请求可能覆盖最新操作**
  - 位置　[MediaPlaybackControllerImpl.kt:68](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/media/player/MediaPlaybackControllerImpl.kt#L68) · [MediaPlaybackControllerImpl.kt:182](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/media/player/MediaPlaybackControllerImpl.kt#L182)
  - 影响　A 播放中请求 B，B 仍在解析时再暂停 A，B 可能随后自动播放。
  - 建议　统一取消过期请求并在切源前校验请求序号，确保取消后归还租约。
  - 验收　延迟 B 的解析执行 A → B → 暂停 A，确认 B 不起播且无租约泄漏。

- [x] **R36 · P2 播放器未知时长覆盖已有有效时长**
  - 已修复　[28cad17](https://github.com/fseasy/imlog-android/commit/28cad171c1a05002ec56e87f0c69523359898f19) 播放器只用正时长更新当前值，未知或零时长时保留已有值。已编译通过，未做真机播放验证。
  - 位置　[ExoPlayerStateHolder.kt:81](../app/src/main/kotlin/top/fseasy/imlog/data/media/player/ExoPlayerStateHolder.kt#L81) · [ExoPlayerStateHolder.kt:190](../app/src/main/kotlin/top/fseasy/imlog/data/media/player/ExoPlayerStateHolder.kt#L190) · [ExoPlayerStateHolder.kt:213](../app/src/main/kotlin/top/fseasy/imlog/data/media/player/ExoPlayerStateHolder.kt#L213)
  - 影响　READY 时 TIME_UNSET 被转换为零，覆盖文件时长后按比例拖动可能失效。
  - 建议　仅在新时长有效时更新，缺失时保留已有正值。
  - 验收　依次返回未知和有效时长，确认进度条与拖动都正确。

### [#67 工程质量与统计](https://github.com/fseasy/imlog-android/issues/67)

- [ ] **R40 · P2 通用协程封装捕获 Throwable**
  - 位置　[CoroutineExt.kt:8](../app/src/main/kotlin/top/fseasy/imlog/common/CoroutineExt.kt#L8) · [CoroutineExt.kt:19](../app/src/main/kotlin/top/fseasy/imlog/common/CoroutineExt.kt#L19)
  - 影响　已正确传播 CancellationException，但严重运行时错误也可能被转成普通失败，重要流程只记日志。
  - 建议　审查调用方，默认捕获可恢复异常，保留取消传播，对关键操作提供明确错误状态。
  - 验收　验证普通异常可恢复，取消原样传播，模拟 AssertionError 不被静默吞掉。

## P3 · 低风险优化与维护（6 项）

### [#63 话题与首页](https://github.com/fseasy/imlog-android/issues/63)

- [ ] **R25 · P3 按用户查 Topic 成员的索引收益待测**
  - 位置　[Topic.sq:37](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/Topic.sq#L37) · [TopicSelect.sq:64](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/TopicSelect.sq#L64)
  - 影响　现有主键以 topic_id 开头，单独按 user_id 计数可能扫描较多记录。单用户场景收益可能有限。
  - 建议　先用 EXPLAIN QUERY PLAN 和真实分布测试，再决定是否增加 (user_id, topic_id) 索引。
  - 验收　记录读写耗时与空间开销，收益不足时保留原结构并记录结论。

### [#65 消息与时间线](https://github.com/fseasy/imlog-android/issues/65)

- [ ] **R27 · P3 消息分隔符重复获取系统时区**
  - 位置　[MessageTimelineViewModel.kt:54](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/timeline/MessageTimelineViewModel.kt#L54) · [ImTimeUtils.kt:8](../app/src/main/kotlin/top/fseasy/imlog/ui/commonmain/util/ImTimeUtils.kt#L8)
  - 影响　每对相邻消息都重新读取当前时区。
  - 建议　在每代分页数据创建时获取一次时区，时区变化时刷新。
  - 验收　验证跨日、切换时区和加载下一页时的分隔符。

### [#66 媒体播放](https://github.com/fseasy/imlog-android/issues/66)

- [ ] **R37 · P3 播放位置缓存缺少容量限制**
  - 位置　[MediaPlaybackControllerImpl.kt:49](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/media/player/MediaPlaybackControllerImpl.kt#L49) · [MediaPlaybackControllerImpl.kt:277](../app/src/main/kotlin/top/fseasy/imlog/data/commonmain/media/player/MediaPlaybackControllerImpl.kt#L277)
  - 影响　长会话切换大量长媒体时，未完成的播放位置可能一直留在内存中。
  - 建议　确认控制器生命周期与实际规模，必要时用有界 LRU，播放结束时清除记录。
  - 验收　连续播放超过容量的媒体，近期断点可恢复且缓存有界。

### [#67 工程质量与统计](https://github.com/fseasy/imlog-android/issues/67)

- [ ] **R07 · P3 统计天数的产品口径待确认**
  - 位置　[MessageStat.sq:4](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/MessageStat.sq#L4) · [ViewScreen.kt:51](../app/src/main/kotlin/top/fseasy/imlog/features/view/ViewScreen.kt#L51) · [ViewScreen.kt:76](../app/src/main/kotlin/top/fseasy/imlog/features/view/ViewScreen.kt#L76)
  - 影响　将经过的完整 24 小时加一，跨午夜两分钟只计一天，也会计入空闲日，影响日均值。
  - 建议　确认需要自然日跨度、使用天数还是实际活跃日，再按目标时区实现相应规则。
  - 验收　覆盖空库、跨午夜、间隔多日、时区切换和日均值。

- [ ] **R43 · P3 录音、绘制和解码职责集中在大文件**
  - 位置　[VoiceComposerStateHolder.kt:45](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/composer2/voice/VoiceComposerStateHolder.kt#L45) · [HoldToRecordOverlay.kt:1](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/composer2/holdtorecord/HoldToRecordOverlay.kt#L1) · [AndroidAudioWaveformExtractor.kt:82](../app/src/main/kotlin/top/fseasy/imlog/data/media/audio/AndroidAudioWaveformExtractor.kt#L82)
  - 影响　录音提交与回滚、动画绘制、解码策略难以单独验证，变更时回归范围较大。
  - 建议　先补 R42 的行为测试，再按职责提取录音提交与回滚、独立绘制组件及解码策略。
  - 验收　逐次拆分并运行录音、手势和长音频用例，检查重组和解码耗时。

- [ ] **R44 · P3 注释拼写和通知渠道 ID 多余空格**
  - 部分完成　[867b9e3](https://github.com/fseasy/imlog-android/commit/867b9e312ff09964c181fc43ae1305df5a1e3298) 注释已修正。为保留已有通知设置，本次未更改渠道 ID。仍待验证新装与升级场景。
  - 位置　[MessagePaging.sq:1](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/MessagePaging.sq#L1) · [Message.sq:76](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/Message.sq#L76) · [TopicSelect.sq:19](../app/src/main/sqldelight/top/fseasy/imlog/sqldelight/TopicSelect.sq#L19) · [AndroidSqliteDriver.kt:9](../app/src/main/kotlin/top/fseasy/imlog/data/database/AndroidSqliteDriver.kt#L9) · [FinishSendAttachmentMessageWorker.kt:19](../app/src/main/kotlin/top/fseasy/imlog/worker/FinishSendAttachmentMessageWorker.kt#L19)
  - 影响　pagenation、thumnail、timeing、DatabseModel 等影响检索。附件渠道 ID 的下划线后有空格，但目前创建和使用同一常量。
  - 建议　修正注释。若渠道已发布，先评估用户设置兼容性，再决定保留原 ID 或迁移。
  - 验收　核对注释及新装和升级后的通知渠道，避免重复创建或丢失设置。

## 已关闭 · 仅开发数据的历史迁移

### [#61 存储与迁移](https://github.com/fseasy/imlog-android/issues/61)

- [x] **R08 · 已关闭 · SAF 未确认源目录为空就尝试删除**
  - 处理决定　仅涉及开发数据的旧版存储迁移（V0 → V1 → V2），接受风险，不修改代码。相同范围的后续审查不再告警。若用于正式用户数据或复用于新迁移，需重新评估。
  - 位置　[SafMigrationFileOps.kt:98](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/SafMigrationFileOps.kt#L98) · [SafMigrationFileOps.kt:138](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/SafMigrationFileOps.kt#L138) · [SafMigrationFileOps.kt:164](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/SafMigrationFileOps.kt#L164) · [SafMigrationFileOps.kt:268](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/SafMigrationFileOps.kt#L268) · [SafMigrationFileOps.kt:297](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/SafMigrationFileOps.kt#L297)

- [x] **R09 · 已关闭 · 部分迁移失败仍推进存储版本**
  - 处理决定　仅涉及开发数据的旧版存储迁移（V0 → V1 → V2），接受风险，不修改代码。相同范围的后续审查不再告警。若用于正式用户数据或复用于新迁移，需重新评估。
  - 位置　[Migration1To2FlattenStorageLayout.kt:136](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/Migration1To2FlattenStorageLayout.kt#L136) · [Migration1To2FlattenStorageLayout.kt:186](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/Migration1To2FlattenStorageLayout.kt#L186) · [Migration1To2FlattenStorageLayout.kt:210](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/Migration1To2FlattenStorageLayout.kt#L210) · [SafMigrationFileOps.kt:225](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/SafMigrationFileOps.kt#L225) · [SafMigrationFileOps.kt:319](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/SafMigrationFileOps.kt#L319) · [AndroidStorageDataMigrationRunner.kt:74](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/AndroidStorageDataMigrationRunner.kt#L74) · [AndroidStorageDataMigrationRunner.kt:84](../app/src/main/kotlin/top/fseasy/imlog/data/storage/migration/AndroidStorageDataMigrationRunner.kt#L84)

## 已关闭 · 文本和引用草稿保存

### [#62 输入与录音](https://github.com/fseasy/imlog-android/issues/62)

- [x] **R29 · 已关闭 · 草稿保存失败后缺少重试（原 P1）**
  - 处理决定　文本和引用草稿按尽力保存处理。接受最后一次写入抛错后，若对应内容不再变化，重新进入会话可能读到旧值或丢失最后一次编辑。保留错误日志，不增加定时重试、待保存标记或退出补写。
  - 现有保障　两种草稿都经 `dbRunner.write` 写入，可重试异常最多尝试 3 次。写入抛错时 `lastPersistedValue` 不前移，后续目标变化会重新检查最新值。文本 `close()` 会提交尚未经过 500 ms 防抖的输入，同值会跳过。引用变更时直接调度保存。
  - 关闭原因　退出补写只有在原写入失败、没有后续变更触发成功保存、且数据库在补写时已经恢复的情况下才有收益。持续故障下重复写入无效。额外的异步补写还可能在快速重进会话后用旧值覆盖新值，实例内的互斥锁无法协调两个会话。基于当前本地草稿用途和已有重试，预计收益低，不值得增加跨会话写入协调逻辑。此判断基于代码路径，暂无故障率统计。
  - 审查边界　仅豁免上述抛错后同值未再调度的问题。UPDATE 返回零行、语音草稿、已发送消息和其他 Store 调用方仍须正常审查。若出现实际丢稿反馈、可复现的频繁失败，或重试策略、保存时机、可靠性要求变化，重新评估。
  - 位置　[StateFlowPersistedStore.kt:55](../app/src/main/kotlin/top/fseasy/imlog/common/StateFlowPersistedStore.kt#L55) · [TextDraftStateHolder.kt:116](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/composer2/TextDraftStateHolder.kt#L116) · [QuotedMessageDraftStateHolder.kt:98](../app/src/main/kotlin/top/fseasy/imlog/features/home/conversation/composer2/QuotedMessageDraftStateHolder.kt#L98)
