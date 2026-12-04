# 我的排班（MySchedule）

一款离线优先的 Android 连续循环排班应用。

## 功能规划
- 月历排班首页，显示每日班次与颜色
- 自定义班次名称、上下班时间和颜色
- 自定义连续循环班表及循环起点
- 以起始日期和当天班次为锚点，自动推算任意日期
- 单日独立调整：只覆盖当天显示，不改变循环相位
- 月度班次统计、提醒和本地备份

## 技术栈
Kotlin、Jetpack Compose、Material 3、Android Gradle Plugin。

## 构建
GitHub Actions 工作流 **Android Debug APK** 会自动构建 Debug APK，可在 Actions 对应运行记录的 Artifacts 下载。

## 排班规则
基础班次由起始日期、起始循环位置和有序循环序列计算。单日调整保存在日期覆盖表中，覆盖只影响对应日期，不改变后续日期的基础循环计算。
