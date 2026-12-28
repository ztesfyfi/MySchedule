# 我的排班（MySchedule）

一款离线优先的 Android 连续循环排班应用，支持按班次管理提醒，并通过系统后台任务在应用未打开时触发提醒。

## 功能

- 月历排班首页：显示每日班次、上下班时间、农历日期和班次颜色。
- 班次管理：自定义名称、上下班时间、跨夜班次和颜色；无时间班次不允许配置上下班提醒。
- 连续循环排班：自定义循环序列、起点和持续天数（最多 3650 天）。
- 单日调整：仅覆盖指定日期，不改变后续循环；支持设置为“未排班”或恢复自动循环。
- 月度统计：班次天数、占比、月工时及 CSV 导出。
- 按班次提醒：分别配置上班/下班提醒、提前分钟列表、声音和震动偏好。
- 桌面 Widget：通过 Jetpack Glance 展示排班信息，直接读取 DataStore 中的正式数据。
- 深色主题：跟随系统外观设置。
- JSON 备份与恢复：兼容历史格式，并可携带每班次提醒配置。
- 香港天文台农历数据：内置当前年度至两年后，按月校验同步并缓存。

## 数据安全

排班数据使用 Preferences DataStore 原子保存。首次启动会自动迁移旧版 SharedPreferences 数据。

- 修改持续天数默认保留原循环起点；只有主动勾选才会以选中日期重设起点。
- 删除班次时必须选择替代班次，循环位置和单日调整会一起替换。
- 恢复备份会替换全部当前数据，操作前会要求确认。
- 班次名称不允许逗号和换行，避免破坏旧版数据格式。
- Widget 不维护排班数据副本，避免与 DataStore 产生双源不一致。

## 提醒说明

- 使用 Android AlarmManager 与 WorkManager 安排上班/下班提醒。
- Android 13 及以上版本需要授予通知权限；精确闹钟能力也受系统设置和设备策略影响。
- 若系统不允许精确闹钟，应用会使用 WorkManager 回退；WorkManager 的触发时间受系统调度约束，不能保证精确到分钟。
- 厂商省电策略可能影响后台执行。请按设备系统提示允许应用通知及必要的后台运行权限。

## 农历同步规则

- 内置资产覆盖当前年度至两年后，离线时可直接显示。
- 打开某个月时会检查该月同步时间。
- 距上次成功同步不足 30 天时不发起请求。
- 同步逐日请求香港天文台接口，必须覆盖当月全部日期且标签合法，才写入缓存和同步时间。
- 请求失败或数据不完整时保留旧缓存，不影响排班功能。
- 缓存和同步时间按支持月份清理，不会长期累积历史数据。

需要更新内置快照时运行：

```bash
python3 scripts/build_hko_lunar_data.py
```

脚本只生成当前年度至两年后的数据，也可用 `--start-year`、`--end-year` 指定相邻的三个年度。

## 技术栈

- Kotlin、Jetpack Compose、Material 3
- AndroidX Preferences DataStore、Jetpack Glance AppWidget
- AlarmManager、WorkManager
- Hilt 依赖注入、Kotlinx Serialization
- OkHttp、JUnit 4

## 构建

需要 JDK 17、Android SDK 35。仓库包含 Gradle Wrapper。

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Debug APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

GitHub Actions 会在 Pull Request 上运行单元测试、Lint 和 Debug 构建；推送到 main 后额外生成签名 Release APK。Release 构建需要配置以下 Secrets：

- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

## 排班规则

基础班次由起始日期、起始循环位置、持续天数和有序循环序列计算。单日调整只覆盖对应日期，不改变后续日期的基础循环计算。日期早于起点或超过持续天数时显示“未排班”。
