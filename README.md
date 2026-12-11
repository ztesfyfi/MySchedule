# 我的排班（MySchedule）

一款离线优先的 Android 连续循环排班应用。

## 功能

- 月历排班首页，显示每日班次、上下班时间和颜色
- 自定义班次名称、时间、跨夜时间和颜色
- 自定义连续循环班表、循环起点和持续天数
- 单日独立调整，支持“未排班”和恢复自动循环
- 按月份统计班次天数、占比和单日调整数量
- JSON 数据导出与恢复，恢复前必须确认
- 香港天文台农历数据：内置当前年度至两年后，按月校验同步并缓存

## 数据安全

排班数据使用 DataStore 原子保存。首次启动会自动迁移旧版 SharedPreferences 数据。

- 修改持续天数默认保留原循环起点；只有主动勾选才会以选中日期重设起点。
- 删除班次时必须选择替代班次，循环位置和单日调整会一起替换，不会静默丢失。
- 恢复备份会替换全部当前数据，操作前会要求确认。
- 班次名称不允许逗号和换行，避免破坏旧版数据格式。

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

## 技术栈

Kotlin、Jetpack Compose、Material 3、AndroidX DataStore、Android Gradle Plugin。
