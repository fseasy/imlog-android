## Result

- Internal Persistent：DB、avatar/、thumbnail/、draft/（日常高频读写、体积可控，由备份流程统一快照到 Shared/backup/）。
- Internal Cache：temp_cache/（临时中转文件，随时可丢）。
- Shared Storage：message/（大体积原始媒体文件，实时落盘不搬运）、backup/（未来给备份逻辑放 DB + avatar/ 快照用）、quarantine/。

## 关于用户头像的存储

最开始的设计，是同时写 internal 和 shared, shared 用作备份；为此还专门在 PathModel 里定义了 Dual，结果这是非常烂的决策——让整个 write 流非常非常复杂——处理 dual 太复杂了。

而经过 Gemini 4 Hydrogen 的点醒，这里其实有 2 种解决方案：

1. 始终以 shared 为 SST，然后在 internal 建立 cache 来加快读取。好处就是外部始终有头像数据，坏处是整个读取、写入流复杂了——要考虑 cache 是否存在，不存在还要拷贝一份
2. 从备份角度出发：db 里存 internal, 而 shared 通过备份流去自动导出。好处是 app 运行时只和 internal 交互，shared 完全交给备份逻辑——职责最恰当。坏处呢？不过就是在备份时注意备份下头像就好了——这很自然，其实算不上坏处。

所以综合一下，选 2 方案最合理。