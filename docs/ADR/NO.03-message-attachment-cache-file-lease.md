# 附件型消息在状态流转中的租约

在【点击发送附件消息】 -> 【消息入库并上屏】 -> 【附件复制到缓存并记录】 
-> 【后台进程处理附件并更新字段】 -> 【后台删除缓存数据】的过程中，
内部缓存数据 (internal cache) 存在读写竞态：

1. 用户/UI 可能在前台读取，具体场景
   1. 全屏看图、全屏看视频
   2. 播放刚发送的音频、视频
2. 后台进程可能在后台删除

为此，引入 FileLeaseManager:

1. 读取 cache 数据用作展示时，建立此文件的租约
2. 后台进程在处理完时，不是直接删除缓存文件，而是像 FileLeaseManager 请求删除。
3. 当 FileLeaseManager 确认没有租户时，才删除此文件

此方案常规情况可以解决 cache 文件的竞态问题，但极端情况可能漏删文件。
这要求我们要定义一个定期后台任务，用于扫描清理已不被需要的 cache 文件。

## 特殊处理：对 thumbnail 的返回的 cache 文件，不考虑租约

此时的 cache 文件即对应内部的临时**源文件**，并非 thumbnail, 只是一个临时替代。

- 正常流里：
  - db -> externalUriStr for raw file
  - db -> internal cache path for raw file [到这里很快，可能取消上一步的渲染]
  - db -> persisted thumbnail path
    
    到这里时，经过了 thumbnail extract 的过程，coil 基本 100% 已经加载好了 -> 已释放了文件 这时 thumbnail 好了，先写 db，推流过去，coil 重新读 和 后台删 cache path 可能是同步的， 但其实已经不是竞态了——因为 cache path 已经被读完加载过了

- 极端情况：thumbnail persisted path 推过来过程中，coil 已经在读 cache 且还没读完，cache 已经被删，
  - 此时 UI 侧还没收到新 path 的推送，coil 读取就会失败。
  - 但是，之后 UI 就会接到新的 path，coil 会再次读新的path
  - 代价就是：中间可能有 error 的闪烁？
  - 这个出现的概率实在可以忽略不计，且结果随数据更新可恢复，所以问题不算大——没必要为此引入租约, 那将把流极大地复杂化，不值得