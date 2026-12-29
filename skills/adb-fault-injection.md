# 用 ADB 验证 R17 迁移异常恢复

仅 Debug 包提供 `FaultReceiver`。接收器要求发送方具有 `android.permission.DUMP`，使用已授权的 ADB shell 发送显式广播。Release 使用空实现，无接收器。当前只接入存储迁移，附件处理不消费故障。

## 准备测试数据

使用专用测试设备或模拟器和可丢弃的旧版开发数据。先在旧版中准备已登录、存储目录可访问、仍需 V0 或 V1 迁移的用户，保存模拟器快照。覆盖安装时保留应用数据，签名必须相同。**安装后先配置故障，再打开应用**。新用户默认已是 V2，不会进入迁移页面。不要回退真实用户的版本号，也不要清除应用数据。

在仓库根目录执行，以下函数适用于 Bash 和 Zsh。多设备时先设置 `ANDROID_SERIAL`。

```sh
adb devices
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk

imlog_fault() {
  adb shell am broadcast --include-stopped-packages \
    -n top.fseasy.imlog/.debugtools.FaultReceiver \
    -a top.fseasy.imlog.DEBUG_FAULT "$@"
}
imlog_start() {
  adb shell am start -n top.fseasy.imlog/.MainActivity
}
imlog_fault --es mode STATUS
```

确认广播返回 `result=-1`，数据为 `OFF` 或当前规则。若出现 `Rejected`，检查枚举大小写和参数类型。无返回数据时检查包是否为 Debug、设备是否允许 shell 发送广播。另开终端观察命中日志。

```sh
adb logcat -v time -s ImlogFault:I
```

## 一次验证多个故障

逐步执行，等页面出现重试按钮后再配置下一条。不要一口气执行所有命令。每次命中会打印 `Triggered`。

**1. 模拟入队拒绝**。没有活跃迁移任务时才会执行入队。启动后应出现重试按钮。

```sh
imlog_fault --es point WORK_ENQUEUE --es mode THROW_ONCE
imlog_start
```

**2. 模拟前台初始化失败**。执行后点重试。Worker 在调用 `setForeground` 前抛出异常，页面应再次允许重试。

```sh
imlog_fault --es point WORK_FOREGROUND --es mode THROW_ONCE
```

**3. 模拟迁移入口异常**。执行后点重试。进入前台后、操作文件前抛出异常，页面应恢复重试按钮。

```sh
imlog_fault --es point MIGRATION_EXECUTION --es mode THROW_ONCE
```

**4. 取消真实任务**。执行后点重试。Worker 通过自身 ID 请求 WorkManager 取消，页面应允许重试。

```sh
imlog_fault --es point MIGRATION_EXECUTION --es mode CANCEL_WORK
```

**5. 验证等待和恢复**。执行后点重试。应显示约 30 秒的环境检查，随后执行实际迁移。成功后自动离开迁移页。若要重复测试，恢复包含旧版应用和测试存储的快照，再覆盖安装。

```sh
imlog_fault --es point MIGRATION_EXECUTION --es mode DELAY --el duration 30000
```

可选的重启测试可在上述延迟命中后执行以下命令。强制停止会影响整个应用，重新启动后应恢复或重新调度迁移。一次性延迟已消费，不会再等 30 秒。此测试与系统低内存回收不同。

```sh
adb shell am force-stop top.fseasy.imlog
imlog_start
```

## 参数和清理

全应用同时保存一条规则，新规则覆盖旧规则。未命中时跨进程重启保留。一次性规则在执行动作前清除，`STATUS` 显示 `OFF` 不代表已开始的延迟结束。清空配置不会终止已经执行的动作。

| mode | 行为 |
| --- | --- |
| THROW_ONCE | 下一次命中抛异常 |
| THROW_ALWAYS | 每次命中抛异常，直到清除或覆盖 |
| DELAY | 仅一次，需传 `--el duration`，单位毫秒，范围 1–120000 |
| CANCEL_WORK | 仅一次，限 WORK_FOREGROUND 和 MIGRATION_EXECUTION |
| STATUS / OFF | 查询或清空，无需 point |

持续失败测试须在仍需迁移时执行。连续点重试验证失败后，清除配置再点重试。

```sh
imlog_fault --es point MIGRATION_EXECUTION --es mode THROW_ALWAYS
imlog_fault --es mode STATUS
# 完成持续失败测试后清理
imlog_fault --es mode OFF
imlog_fault --es mode STATUS
```

## 扩展

在 `FaultPoint` 中添加枚举，在目标挂起函数调用 `FaultInjector.check(context, point)`。支持取消的 Worker 还须传 `id`，并在 `FaultRule` 中维护允许取消的点。故障应放在业务异常处理范围内。避免在已开始修改文件的临界区注入。控制逻辑和单测分别位于 `src/debug`、`src/testDebug`。
