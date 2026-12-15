# 存储与数据库实现方案备忘

## 1. 存储分层与路径规则（去 `Dual`、去 `topic_id`）
* **`Shared Storage`（SAF）**：只放体积较大的消息原始附件（`message/`）及未来的备份包（`backup/`）。`StorageRepository.writeFile` 统一返回 **SAF 实际落盘后的路径**存入 DB。
* **`Internal Persistent`**：存放 DB、`avatar/`、`thumbnail/`、`draft/`。取消实时双写 `Dual`，头像等小资产统一由未来的**备份流程**随 DB 快照一起导出到 `Shared`，保证快照一致性。
* **`Internal Cache`**：仅作临时中转。
* **路径扁平化**：附件路径移除 `$topic_id`（防止转发失效），保留年月/10日分片 + 防同毫秒碰撞后缀。

## 关于用户头像的存储

最开始的设计，是同时写 internal 和 shared, shared 用作备份；为此还专门在 PathModel 里定义了 Dual，结果这是非常烂的决策——让整个 write 流非常非常复杂——处理 dual 太复杂了。

而经过 Gemini 4 Hydrogen 的点醒，这里其实有 2 种解决方案：

1. 始终以 shared 为 SST，然后在 internal 建立 cache 来加快读取。好处就是外部始终有头像数据，坏处是整个读取、写入流复杂了——要考虑 cache 是否存在，不存在还要拷贝一份
2. 从备份角度出发：db 里存 internal, 而 shared 通过备份流去自动导出。好处是 app 运行时只和 internal 交互，shared 完全交给备份逻辑——职责最恰当。坏处呢？不过就是在备份时注意备份下头像就好了——这很自然，其实算不上坏处。

所以综合一下，选 2 方案最合理。让属于备份的逻辑，就留到备份里

## 关于存 filename 还是 path

最开始为了省空间，存 filename. 还和 topic-id, user-id, timestamp 强绑定

问题：
1. 转发实现不了
2. 重建太复杂
3. 未来迁移性太差

其中 1 直接废掉了这个设计，最终方案是：

- 直接存 path

- path 存储不用 Json, 效率太低，单独定义一个 path encoder 即可，即 `AppManagedPathCodec`

## 关于 Shared Storage Root 的绑定，以及目录设计

基于 ADR No.1, 现在是单用户：

### Shared Storage Root 绑定到 app 级别

### Shared Storage 目录定义

```
/selected-dir
  | - /imlog(我的 app 名字）
      | app/ （存储 app 的数据，比如用于同步的 db，登录 user id 等. 我还需要根据这个存储，反向恢复出用户的db，目前我是打算这个存储是可以恢复应用状态的——我没有 server，或者说 server 不会存用户数据信息）
      | user/ 此用户的所有个人数据
      | imlog-storage.txt marker 文件
```

### Shared Storage 目标

1. 支持反向恢复全量状态

  不再只是一个“附件存放点”，而是一个**自包含的本地数据保险箱（类似一个便携的 Vault/Archive）**：换新手机或重装 App 时，用户只需重新授权一次 `/selected-dir`，App 就能顺着 `imlog/app/` 恢复数据库和登录状态，再挂载 `user` 恢复所有媒体文件



## 实现备忘

### 路径序列化与 SQLDelight 适配（`commonMain`）
* **单一编解码器 `AppManagedPathCodec`**：
  * 格式：`shared/...`、`internal:persistent/...`、`internal:cache/...`；
  * 仅转义段内 `%`（`%25`）与 `/`（`%2F`），保持中文与空格在数据库里可读，且对 `List<String>` 严格双射无损。
  * 同时供 SQLDelight `ColumnAdapter` 与 `kotlinx.serialization`（`StoragePathDto` / `KSerializer`）复用。
* **Adapter 与 Factory**：
  * 通过 `inline reified` 工厂 + `object ... by` 委托提供 `AppManagedPathColumnAdapter`、`InternalPathColumnAdapter`、`SharedPathColumnAdapter`；
  * `AppDatabaseFactory` 收口在 `commonMain` 统一装配所有 `ColumnAdapter`，各端仅负责提供 `SqlDriver`。
* **表约束与索引**：
  * `user_init_data` 增加 `singleton_guard INTEGER NOT NULL UNIQUE DEFAULT 1 CHECK (singleton_guard = 1)` 锁死单行。
  * `messages` 增加局部索引 `idx_messages_file_path`、`idx_messages_thumbnail_path`（`WHERE ... IS NOT NULL`），转发后删除消息时通过 `EXISTS` 确认无其他引用再删物理文件。

### 数据库与旧文件两阶段迁移
* **第一阶段（DB 迁移，零文件 I/O）**：
  1. `2.sqm`：`messages` 等表新增 `*_path` 列（保留旧 `*_filename` 列）。
  2. `AfterVersion(2)`（位于 `commonMain`）：Kotlin 使用冻结的历史路径规则把旧 `filename` 回填到新列；旧路径与新路径在 DB 中和平共存，不阻塞开库。
  3. `3.sqm`：重建 `messages` 表删掉旧 `filename` 列（兼容 Android 14 以下）并重建全部 5 个索引。
  4. **外键坑避让**：`db.setForeignKeyConstraintsEnabled(true)` 置于 `AndroidSqliteDriver.Callback.onOpen`（而非 `onConfigure`），防止 `DROP TABLE` 触发子表 `ON DELETE CASCADE` 误删。
* **第二阶段（可选异步文件搬运）**：
  * App 正常运行后后台执行，幂等可中断：移动/复制旧路径文件到新结构 $\rightarrow$ 以实际路径更新 DB $\rightarrow$ 删旧文件。

### 缩略图生成配套修正
* 后台缩略图生成与 UI Coil 硬件位图缓存本身不复用，显式禁用后台请求的 `memoryCachePolicy` / `diskCachePolicy`。
* 分辨率上限对齐 UI 气泡从 `540 x 360` 改为 **`704 x 960`**（3.2x 密度），增加 **`minShortEdge = 480`** 保底，避免长图/宽图被 UI `ContentScale.Crop` 二次放大发糊。
* 写 DB 失败或协程取消时，在 `withContext(NonCancellable)` 中清理已生成的缩略图文件，杜绝孤儿文件。