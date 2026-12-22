# 狮课表 v0.6 重构实施计划

> **For agentic workers:** Execute task-by-task, running unit tests after each milestone and verifying end-to-end on the Android emulator before completion.

**Goal:** 在 `d:\Android\project` 原地重构狮课表 App 与桌面小组件，完整保留 v0.5 基础功能与本地数据兼容，全面升级为「现代学院纸感」UI 质感，并修复审计定位的 35 项缺陷。

**Architecture:** 保留 Kotlin + Jetpack Compose + PDFBox-Android + `org.json` 轻量内核，将单文件巨型 UI 拆分为 `theme/`、`components/`、`ScheduleScreen.kt`、`AgendaScreen.kt`，统一日期权威源与原子存储锁，修复闹钟/通知/小组件全链路同步问题。

**Tech Stack:** Kotlin 2.2, Jetpack Compose (Material 3, BOM 2026.02.01), PDFBox-Android 2.0.27, JUnit 4, Android SDK 37.

**Spec:** `docs/superpowers/specs/2026-12-22-lion-schedule-redesign-design.md`

---

### Task 1: 数据层与日期工具加固（`DateUtil`, `ClassTime`, `Course`, `ScheduleStore`, `Agenda`, `PdfScheduleParser`）
- **Files:**
  - Modify: `app/src/main/java/com/example/demo/data/DateUtil.kt`
  - Modify: `app/src/main/java/com/example/demo/data/ClassTime.kt`
  - Modify: `app/src/main/java/com/example/demo/data/Course.kt`
  - Modify: `app/src/main/java/com/example/demo/data/ScheduleStore.kt`
  - Modify: `app/src/main/java/com/example/demo/data/Agenda.kt`
  - Modify: `app/src/main/java/com/example/demo/data/PdfScheduleParser.kt`
  - Create: `app/src/test/java/com/example/demo/DateUtilTest.kt`
  - Create: `app/src/test/java/com/example/demo/CourseAndParserTest.kt`
- **Key fixes:** `floorDiv` 周次计算、DST 安全日期转换、`mondayOf` 对齐、原子写入（tmp + rename）、`@Synchronized`、`ClassTime.currentTimeProgress`、PDF 单周/多段周/全角冒号/无节次处理。
- **Verify:** `./gradlew testDebugUnitTest` 全部通过（原有 16 项 + 新增全部通过）。

### Task 2: 通知、闹钟与 ViewModel 并发链路修复（`CourseNotify`, `AgendaScheduler`, `ScheduleViewModel`, `AndroidManifest`）
- **Files:**
  - Modify: `app/src/main/AndroidManifest.xml`
  - Modify: `app/src/main/java/com/example/demo/notify/CourseNotify.kt`
  - Modify: `app/src/main/java/com/example/demo/notify/AgendaScheduler.kt`
  - Modify: `app/src/main/java/com/example/demo/ui/ScheduleViewModel.kt`
- **Key fixes:** `MainActivity` `singleTop`；`ReminderScheduler` 重排前取消全部旧槽位、独立通知 ID、午夜/开机刷新小组件、`goAsync` 后台执行；`AgendaScheduler` 安全 ID 映射、`goAsync`、无通知权限保护、试听可手动停止；`ScheduleViewModel` 增加 `scheduleMutex`、`setTermStart` 空课表可用并刷新通知/小组件、`importPdf` 保留 `termStartEpochDay`、`consumeImportState()`。
- **Verify:** `./gradlew testDebugUnitTest` 编译并通过。

### Task 3: 统一视觉色板与桌面小组件重构（`CoursePalette`, `Theme`, `ScheduleWidgetProvider`, `widget_schedule.xml`）
- **Files:**
  - Create: `app/src/main/java/com/example/demo/ui/theme/CoursePalette.kt`
  - Modify: `app/src/main/java/com/example/demo/ui/theme/Theme.kt`
  - Modify: `app/src/main/java/com/example/demo/widget/ScheduleWidgetProvider.kt`
  - Modify: `app/src/main/res/layout/widget_schedule.xml`
- **Key fixes:** App 与小组件共享同一套「现代学院纸感」浅/深色板；小组件按 `AppWidgetOptions` 动态宽高渲染防拉伸、系统深浅色自适应、长课名精确截断防串栏、`+N` 溢出提示、集成今日/明日已启用日程、复用 `DateUtil` 修复 `weekOf`。
- **Verify:** `./gradlew assembleDebug` 编译通过。

### Task 4: 全新「现代学院纸感」UI 拆分与重建（`components/*`, `ScheduleScreen`, `AgendaScreen`, `MainActivity`）
- **Files:**
  - Modify: `app/src/main/java/com/example/demo/MainActivity.kt`
  - Create: `app/src/main/java/com/example/demo/ui/components/ScheduleHeader.kt`
  - Create: `app/src/main/java/com/example/demo/ui/components/TimetableGrid.kt`
  - Create: `app/src/main/java/com/example/demo/ui/components/CourseDetailSheet.kt`
  - Create: `app/src/main/java/com/example/demo/ui/components/CourseEditSheet.kt`
  - Create: `app/src/main/java/com/example/demo/ui/components/SettingsSheet.kt`
  - Create: `app/src/main/java/com/example/demo/ui/components/EmptyScheduleState.kt`
  - Modify: `app/src/main/java/com/example/demo/ui/ScheduleScreen.kt`
  - Modify: `app/src/main/java/com/example/demo/ui/AgendaScreen.kt`
  - Remove/Replace: `app/src/main/java/com/example/demo/ui/CourseEditDialog.kt` (迁移到 `CourseEditSheet.kt`)
- **Key fixes:** 全套 BottomSheet、柔和粉彩课程块 + 左侧色条、暖琥珀日程块（层级高于非本周课）、实时当前时间红线、同格多课冲突并排/角标+点击列表、跨午夜自动刷新、开学日期周一自动对齐、`FlowRow` 防止窄屏裁剪、编辑保留隐藏字段、退出编辑器停止试听、角标排除已过期一次性日程。
- **Verify:** `./gradlew testDebugUnitTest assembleDebug` 全部通过。

### Task 5: 模拟器端到端实测、视觉走查与交付
- 启动 `Medium_Phone` 模拟器，安装 `app-debug.apk`。
- 走查核心用户链路并截图确认：空态 → 手动加课（含同格冲突）→ 详情/编辑/删除 → 日程新建/列表/课表联动 → 设置/开学日期 → 深色模式切换。
- 修复实测中发现的任何视觉或交互问题，同步更新 `app/build.gradle.kts` 版本号为 `0.6`（`versionCode = 30`）并输出 `release/狮课表-v0.6-测试版.apk`。
