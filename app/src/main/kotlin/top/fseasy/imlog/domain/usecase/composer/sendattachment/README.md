# `sendAttachment` 附件发送模块设计规范与说明

## 1. 整体架构：两段式流水线

附件发送拆分为 **Ingestion（调度前入库与暂存）** 和 **Background Pipeline（后台幂等处理）** 两段，解耦 UI 响应速度与耗时的媒体处理、共享存储写入。

```text
[1] 外部挑选附件 (SendPickedAttachmentsUseCase)
    ├─ 并发解析元数据 (Semaphore 有界并发)
    ├─ 单事务批量入库 (InitializeAttachmentMessagesUseCase: Message + TaskState + lastReadId)
    │    └─ 至此立即返回 UI，避免拷贝大文件阻塞界面
    └─ applicationScope 后台流水线:
         └─ 拷贝外部 URI -> Internal Cache (StagePickedFileToCacheUseCase)
         └─ 入队后台任务 (ScheduleBackgroundTaskUseCase)

[1'] 语音发送 (SendVoiceMessageUseCase)
    ├─ 录音文件已在 Internal Cache
    ├─ 单事务入库 (NonCancellable: Message + TaskState[internalCachePath])
    └─ 入队后台任务 (ScheduleBackgroundTaskUseCase)

                    ▼ (进入后台任务引擎)

[2] 后台管线 (FinishSendAttachmentMessageWorker -> ProcessAttachmentUseCase)
    ├─ Image / Video : ReviewMetadata ─▶ GenerateThumbnail ─▶ CopyToSharedStorage ─▶ Cleanup
    ├─ Voice         : RemuxAudio     ─▶ ReviewMetadata    ─▶ CopyToSharedStorage ─▶ Cleanup
    └─ Audio / File  : ReviewMetadata                      ─▶ CopyToSharedStorage ─▶ Cleanup
```

- **TaskState 表生命周期**：`message_attachment_processing_task_states` 与 `messages` 存在 `ON DELETE CASCADE` 外键级联删除；任务在 `Cleanup` 成功完成后删除该行。**行存在 = 仍在处理或失败待重试；行不存在 = 已完成或消息已删。**

---

## 2. 阶段模型与归因规范

### 2.1 `AttachmentProcessingPhase` 与 `AttachmentProcessingStage`
`error_stage` 在 DB 中存为扁平枚举，代码侧通过 `phase` 严格区分恢复职责：

| Phase | Stage | 含义 | 恢复方式 |
| :--- | :--- | :--- | :--- |
| **`PRE_BACKGROUND`** | `CopyExternalToInternalCache` | 外部 URI 拷贝到内部缓存（含写入 `internalCachePath`） | 启动补偿扫描 / 用户手动重试 |
| **`PRE_BACKGROUND`** | `EnqueueBackgroundTask` | 调度后台任务入队 | 启动补偿扫描 / 用户手动重试 |
| **`BACKGROUND`** | `ReadingTask` | 进入具体 Step 前读取任务状态 | 后台引擎自动退避重试 → 耗尽转手动 |
| **`BACKGROUND`** | `ReviewMetadata` | 补充探测 size / mime / 宽高 / 时长 | 同上 |
| **`BACKGROUND`** | `RemuxAudio` | 长语音（≥10s）ADTS AAC 转封装 M4A | 同上 |
| **`BACKGROUND`** | `GenerateThumbnail` | 图片/视频生成缩略图 | 同上 |
| **`BACKGROUND`** | `CopyToSharedStorage` | 内部缓存拷贝至共享存储并写入 `persistedPath` | 同上 |
| **`BACKGROUND`** | `Cleanup` | 删除 TaskState 行并释放内部缓存租约 | 同上 |

### 2.2 归因原则
1. **不设横向技术阶段（无 `PersistState`）**：任何步骤的 DB 写入失败，直接归因到当前执行的业务 `stage`，避免丢失失败现场与重试起点。
2. **`Step` 与 `Stage` 分离（组合而非继承）**：`Step` 是带 Repository/Service 依赖的执行器，`Stage` 是纯枚举值标识。`Step` 仅通过 `override val stage` 持有它，禁止让 `Step` 直接继承 `Stage`。
3. **跨阶段异常显式覆盖**：当后台 Step 发现 `internalCachePath == null` 时，必须抛出带 `overrideStage = CopyExternalToInternalCache` 的 `PermanentStepException`，避免错误归因到当前后台 Step。

---

## 3. 纯异常流与重试策略规范

### 3.1 统一异常收口
- 所有 `AttachmentProcessingStep.execute(task)` 返回 `Unit`，不再在 Step 内部包装 `StageResult`；
- 异常统一由 `ProcessAttachmentUseCase`（后台）和 `SendPickedAttachmentsUseCase`（前台暂存）捕获并按 `Throwable.isAttachmentStepRetryable()` 分类。

### 3.2 可重试 vs 永久失败判定
- **永久失败（`errorUserRetryable = false`，不浪费后台退避重试）**：
  - `PermanentStepException`（如 `internalCachePath == null`、源文件为空、`displayName == null`、写 DB `affectedRows == 0` 即消息已被删）；
  - `StorageException` 中的 `RootUnavailable`、`InvalidPath`、`NotFound`、`PermissionDenied`。
- **可重试失败（`errorUserRetryable = true`）**：
  - `StorageException.IoFailed`、DB 锁/I/O 异常、缩略图生成异常及其他未预期 `Exception`。
  - 后台引擎在达到 `DEFAULT_MAX_RETRIES` 后由 Worker 调用 `onRetriesExhausted(messageId, failedStage)` 落库，交由用户手动重试。

### 3.3 Best-effort 降级例外（内部吞掉，不抛异常）
以下场景允许降级跳过、保障主文件最终能发送成功，**禁止向外抛出中断流水线**：
1. **`RemuxAdtsVoiceToM4aStep`**：转封装异常或检测到明显截断（`isSignificantlyTruncated`）→ 记录日志，自动清理临时 M4A，沿用原 `.aac` 继续后续步骤；
2. **`GenerateThumbnailStep`**：图片/视频宽高无效（`null` 或 `<= 0`）→ 记录日志直接 `return`，跳过缩略图生成，保证原文件能进入 `CopyToSharedStorageStep`。

---

## 4. 幂等性与检查点设计

后台任务重试时**总是从第 0 个 Step 重新执行**，不记录“上次跑到第几步”。各 Step 必须根据 DB 已有字段实现幂等跳过：

1. **`RemuxAdtsVoiceToM4aStep`**：`mimeType == "audio/mp4"` 且文件名以 `.m4a` 结尾（或已知时长 `< 10s`）→ 跳过；
2. **`ReviewMetadataStep`**：size / mime / 宽高 / 时长均已有效 → 跳过；
3. **`GenerateThumbnailStep`**：`task.thumbnailPath != null` → 跳过；
4. **`CopyToSharedStorageStep`**：`task.persistedPath != null` → 跳过；
5. **`CleanupTaskStep`（顺序铁律）**：
   - **必须先删 DB 行（`deleteAttachmentProcessingTaskState`），再调用 `globalLeaseManager.requestDelete(internalCachePath)`**；
   - `deleteAttachmentProcessingTaskState` 必须在 `if (internalCachePath != null)` 之外执行；
   - 租约释放失败只打日志、不抛异常触发重试（防止文件已被清理但 DB 行还在时，下次重试导致前置步骤误判为永久失败）。

---

## 5. 文件与 DB 原子一致性规范（防孤儿/半成品文件）

系统分两层保证“**失败或协程取消时不留垃圾文件，成功提交后绝不误删**”：

### 5.1 底层 I/O 原子清理：`AndroidStorageRepository.executeWrite()`
- 覆盖 `writeFile`、`copyFile`、`copyFromUri`；
- 在 `block(tgtUri)` 抛出任意 `Throwable`（含 `CancellationException`）时，在 `NonCancellable` 下删除已创建的目标 URI（`Shared` 必删；`Internal` 仅在写入前原本不存在时删除）。

### 5.2 业务层事务保护：`StorageRepository.withProvisionalFiles`
所有“**先产出新文件、再写 DB 记录路径**”的 Step / UseCase（`StagePickedFileToCache`、`RemuxAudio`、`GenerateThumbnail`、`CopyToSharedStorage`）**必须**使用该作用域，禁止手写零散的 `deleteFile`：

1. **新产出的文件**：写入前（如 `m4aCachePath`）或 `StorageRepository` 返回实际路径后（如 `result.actualPath`）立即调用 `track(path)`；**严禁 `track` 原始输入文件**；
2. **DB 提交**：统一使用 `commitWithDb(path) { ... }`：
   - 先 `ensureActive()` 检查取消；
   - 在 `NonCancellable` 中执行 DB 更新；
   - **仅当返回 `true` 时解除追踪**；若返回 `false`（`affectedRows == 0`）、抛异常、降级 `return` 或协程被取消，退出 `withProvisionalFiles` 时 `finally` 自动同步清理所有未提交文件。

---

## 6. 后台调度与 Android 平台约束

1. **任务去重**：`AndroidBackgroundTaskRunner` 统一使用 `"process_attachment_${messageId.value}"` + `ExistingWorkPolicy.KEEP`，保证崩溃恢复或重复触发不会并发启动多个 Worker。
2. **严禁吞掉 `CancellationException`**：`FinishSendAttachmentMessageWorker.doWork()` 的 `catch` 块必须先单独 `catch (e: CancellationException) { throw e }`，禁止被 `catch (e: Exception)` 捕获后误调 `onRetriesExhausted` 或 `Result.retry()`。
3. **API 30 Expedited 兼容**：由于 `minSdk = 30`（Android 11），开启 `setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)` 的 Worker **必须实现 `getForegroundInfo()`**，通过 `WorkerNotificationHelper` 返回 `FOREGROUND_SERVICE_TYPE_DATA_SYNC` 前台通知。

---

## 7. 新增 / 修改 Step 开发 Checklist

- [ ] 在 `AttachmentProcessingStage` 注册枚举并明确 `phase`（`PRE_BACKGROUND` / `BACKGROUND`），对应 `Step` 实现 `override val stage`；
- [ ] Step 入口用 `task.requireInternalCachePath()` 校验缓存（缺失时自动归因 `CopyExternalToInternalCache`）；
- [ ] 开头做好基于 DB 字段的幂等跳过判断；
- [ ] 产出新文件并用 DB 记录路径时，必须包裹在 `storageRepository.withProvisionalFiles` + `commitWithDb` 中；
- [ ] 不可自动恢复的错误显式抛 `PermanentStepException`；有意的降级（如非核心增强失败）在内部记录日志并正常 `return`。

---

## 8. 后续待补齐机制（TODO）

1. **启动滞留任务恢复扫描**：进程在大文件 `copyFromUri` 期间或入库后入队前被杀时，DB 会残留 `error_stage == NULL` 的无主记录。需在进程启动时记录 `recoveryCutoff = Clock.System.now()`，扫描 `task_start_time < recoveryCutoff && error_stage IS NULL` 的记录：
   - `internal_cached_file_path == null` → 直接标为 `CopyExternalToInternalCache`（`errorUserRetryable = true`），交由用户手动重试；
   - `internal_cached_file_path != null` → 统一补调 `ScheduleBackgroundTaskUseCase`（依赖 `ExistingWorkPolicy.KEEP` 自动去重）。
2. **用户手动重试 UseCase**：按 `task.internalCachePath == null`（或 `errorStage.phase == PRE_BACKGROUND` 且无缓存）决定从 `StagePickedFileToCacheUseCase` 起步，还是直接重新入队后台任务。