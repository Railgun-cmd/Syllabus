# 狮课表 v0.6 重构设计文档（Modern Editorial UI + 全量缺陷修复 + 统一风格桌面小组件）

**日期**：2026-12-22  
**目标仓库**：`d:\Android\project`（原 v0.5 基线已备份至 tag `backup-v0.5-original`、分支 `backup/v0.5-original` 与 `d:\Android\project-backup-v0.5.zip`）

---

## 1. 目标与边界

### 核心目标
1. **100% 保留 v0.5 基础功能与数据兼容**：
   - 正方教务 PDF 导入（班级课表 + 个人课表）
   - 周视图课表（10 节、左右滑动换周、按钮切换、自动定位当周、非本周与已上状态区分）
   - 课程手动增删改与详情查看
   - 独立自定义日程（仅一次 / 每周 / 单周 / 双周、任意分钟、自由时长、自定义铃声、试听、启用/暂停、删除取消闹钟、课表联动显示）
   - 通知栏「今日课程」常驻通知 + 上课前 30 分钟提醒
   - 桌面「今天 / 明天」双栏小组件
   - 保留原包名 `com.example.demo` 与本地 `files/schedule.json` / `files/agenda.json` 兼容。
2. **全面提升 UI 质感（App + 桌面小组件统一风格）**：
   - 视觉语言：**「现代学院纸感 · 柔和层次（Modern Editorial / Soft Tinted）」**。
   - 浅色画布暖白 `#F7F6F2` + 纯白浮层 `#FFFFFF`；深色画布深墨 `#12141A` + 浮层 `#1B1F2A`。
   - 课程卡片：柔和低饱和莫兰迪粉彩底色 + 左侧 3dp 主题饱和色条 + 高对比深色文字（深色模式下为柔和暗 tinted 底色 + 亮色高对比文字），圆角 10dp，清晰的排版层次（课名 SemiBold、教室 `@xxx` 次级弱化、状态胶囊标签）。
   - 日程卡片：暖琥珀低饱和底色 + 左侧 3dp 琥珀色条 + 极细琥珀描边 + 胶囊时间标（如 `16:05`），与课程一眼区分，且渲染层级在「非本周」课程之上，不再被遮挡。
   - 去掉生硬粗灰网格，改为极淡水平节次引导线 + **实时红色当前时间指示线（带左侧小圆点）**。
   - 顶部栏极简两层：左大号周次标题 + 日期副标题 + 非本周时的「回本周」胶囊按钮；右圆角柔和图标按钮（日程带数字角标 / 添加课程 / 更多设置）。
   - 交互升级：课程详情、课程编辑、同格冲突选择、设置页均采用圆角 `ModalBottomSheet`（带拖拽手柄与流畅滚动），告别简陋 AlertDialog。
   - 桌面小组件统一风格：与 App 共享同一套色板、柔和粉彩卡片 + 左侧色条、支持系统深浅色切换、自动按小组件实际宽高生成防拉伸位图、长课名智能截断防串栏、超过 3 条显示 `+N 项` 提示，同时展示今日/明日已启用日程（带琥珀色条与时间）。
3. **系统性修复审计出的 35 项 Bug**：
   - **日期与时间**：统一到 `DateUtil.kt`（删除 `ScheduleScreen.kt` 重复实现）；使用 `Math.floorDiv` 修复开学前 1–6 天误判第 1 周及小组件第 0/-1 周 bug；`TermStartPicker` 选定任意日期自动对齐到该周周一（并提示）；`today`/`todayDow` 随 30s 定时器和 `ON_RESUME` 自动刷新，跨午夜不失效；DST 安全日期换算。
   - **存储与并发**：`ScheduleStore` 与 `AgendaStore` 均采用 `@Synchronized` + 临时文件原子写入（`tmp.writeText` → `renameTo`）；`ScheduleViewModel` 增加 `scheduleMutex` 保护课程与元信息读写；`setTermStart` 支持空课表时保存并同步刷新课程提醒与桌面小组件；`importPdf` 保留已配置的 `termStartEpochDay`；`importState` 消费后重置为 `Idle` 避免旋转重弹；`init` 合并加载避免并发重排闹钟。
   - **闹钟与通知**：`ReminderScheduler.reschedule` 重排前先取消所有旧槽位闹钟；同时间多门课使用独立通知 ID；授权 `POST_NOTIFICATIONS` 后立即刷新通知；`ReminderReceiver` 在午夜刷新与开机广播同步刷新桌面小组件，并使用 `goAsync()` 移至后台线程；`AgendaReceiver` 使用 `goAsync()` + 无通知权限时不再无声控盲播 30s；`AgendaScheduler` 使用安全 `PendingIntent`/通知 ID 映射；`ONCE` 日程过期/响铃后不在角标中虚计数；试听铃声在关闭编辑器时自动停止。
   - **PDF 解析与课程编辑**：`CourseEditDialog` 保留 `classNo`/`isOther`/`totalWeeks` 等隐藏字段；`PdfScheduleParser` 支持单周（`5周`）与多段周（`1-3周,5-8周` 展开为合理范围或拆分条目）、全角/半角冒号兼容、过滤无节次幽灵课（或归入「其他课程」区域在设置/底部可查看）；UI 容错处理 `periodEnd > 10`（修正 `todayEnded` 误判）。
   - **布局与冲突**：同格多门课/日程不再互相覆盖，改为同格内并排/叠层显示并在角标标出 `+N`，点击弹出冲突选择 BottomSheet；`CourseBlock` 增加 `maxLines`/`TextOverflow.Ellipsis`；编辑器 Chip 行改为 `FlowRow` 防止窄屏裁剪；`MainActivity` 设置 `launchMode="singleTop"`。

### 非目标
- 不引入 Room / Hilt / Navigation Compose 等重型框架。
- 不做云端账号同步或教务系统爬虫登录（保持纯本地零联网定位）。

---

## 2. 模块与文件结构

```text
app/src/main/java/com/example/demo/
├── MainActivity.kt                      # singleTop + EdgeToEdge + 动态深浅色状态栏
├── data/
│   ├── DateUtil.kt                      # 唯一日期权威源（floorDiv / 周一对齐 / 周次计算）
│   ├── ClassTime.kt                     # 10 节作息表 + 当前时间线 Y 比例计算
│   ├── Course.kt                        # 课程模型 + 安全配色索引 + 唯一 ID
│   ├── Agenda.kt                        # 日程模型 + 原子读写 AgendaStore + 时间计算
│   ├── ScheduleStore.kt                 # 线程安全 + 原子写入 ScheduleStore
│   └── PdfScheduleParser.kt             # 加固版正方 PDF 解析器
├── notify/
│   ├── CourseNotify.kt                  # 今日常驻 + 课前30分（先取消旧闹钟 + 独立ID + 同步小组件）
│   └── AgendaScheduler.kt               # 日程闹钟 + 铃声管理 + goAsync + 试听清理
├── widget/
│   └── ScheduleWidgetProvider.kt        # 现代学院纸感双栏小组件（深浅色 + 防拉伸 + 截断 + +N + 日程）
└── ui/
    ├── ScheduleViewModel.kt             # scheduleMutex + agendaMutex + 统一副作用触发 + 消费重置
    ├── theme/
    │   ├── Theme.kt                     # Modern Editorial 浅色/深色 ColorScheme + Typography
    │   └── CoursePalette.kt             # 10 组柔和粉彩课程色板 + 琥珀日程色板（App 与 Widget 共用）
    ├── components/
    │   ├── ScheduleHeader.kt            # 极简两层顶栏 + 回本周胶囊 + 星期日期条
    │   ├── TimetableGrid.kt             # 柔和周视图网格 + 实时时间线 + 冲突分栏/角标
    │   ├── CourseDetailSheet.kt         # 课程详情 BottomSheet + 冲突选择 BottomSheet
    │   ├── CourseEditSheet.kt           # 课程新增/编辑 BottomSheet（FlowRow Chip）
    │   ├── SettingsSheet.kt             # 设置 + 课表信息 + 其他课程查看 + 开学日期选择
    │   └── EmptyScheduleState.kt        # 高质感空态引导页
    ├── ScheduleScreen.kt                # 精简主容器（状态编排 + Pager + Sheet 调度）
    └── AgendaScreen.kt                  # 现代学院纸感独立日程页 + BottomSheet 编辑器
```

---

## 3. 验收与测试策略

1. **JVM 单元测试**（`./gradlew testDebugUnitTest`）：
   - 保留并全部通过原有 16 项 `AgendaTimeTest`。
   - 新增 `DateUtilTest`（`floorDiv` 开学前日期、周一对齐、跨年/长学期周次）。
   - 新增 `CourseAndStoreTest`（`Course.activeInWeek`、`withUniqueIds`、配色索引 `Int.MIN_VALUE` 安全、`ScheduleStore`/`AgendaStore` 原子读写与并发）。
   - 新增 `PdfScheduleParserTest`（单周、多段周、单双周、全角冒号、无节次保护、其他课程解析）。
2. **构建验证**：
   - `./gradlew assembleDebug` 零错误零警告级阻断，产出新版 APK 同步至 `release/狮课表-v0.6-测试版.apk`。
3. **Android 模拟器端到端实测**：
   - 启动本机 `Medium_Phone`（API 37）模拟器，安装并运行新版 APK。
   - 端到端验证：空态页 → 手动添加课程（含同格冲突两门课）→ 课表渲染与冲突点击 → 编辑/删除课程 → 新建日程（单双周/仅一次）→ 课表联动显示 → 切换深浅色主题 → 截屏人工视觉走查确认无裁剪、无重叠、光学居中与质感达标。
