package com.example.demo.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.demo.data.AgendaTime
import com.example.demo.data.Course
import com.example.demo.data.DateUtil
import com.example.demo.ui.components.CourseDetailSheet
import com.example.demo.ui.components.CourseEditSheet
import com.example.demo.ui.components.EmptyScheduleState
import com.example.demo.ui.components.GridEntry
import com.example.demo.ui.components.ScheduleHeader
import com.example.demo.ui.components.SettingsSheet
import com.example.demo.ui.components.SlotConflictSheet
import com.example.demo.ui.components.TermStartDateDialog
import com.example.demo.ui.components.TimetableGrid
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MIN_WEEKS = 25

@Composable
fun ScheduleScreen(vm: ScheduleViewModel = viewModel()) {
    val loaded by vm.loaded.collectAsState()
    val meta by vm.meta.collectAsState()
    val courses by vm.courses.collectAsState()
    val agenda by vm.agenda.collectAsState()
    val importState by vm.importState.collectAsState()

    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Android 13+ 通知权限：授权成功后立即刷新常驻通知与提醒
    val notifyPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) vm.refreshSystemIntegrations()
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(
                ctx, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) notifyPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // 动态时钟状态：每 30 秒及回到前台时同步刷新，彻底解决跨午夜不更新问题
    var today by remember { mutableLongStateOf(DateUtil.today()) }
    var nowMinutes by remember { mutableIntStateOf(DateUtil.nowMinutesOfDay()) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val todayDow = remember(today) { DateUtil.dowOf(today) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            today = DateUtil.today()
            nowMinutes = DateUtil.nowMinutesOfDay()
            nowMillis = System.currentTimeMillis()
        }
    }

    var skipNextAutoJump by remember { mutableStateOf(false) }
    var resumeTrigger by remember { mutableIntStateOf(0) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                today = DateUtil.today()
                nowMinutes = DateUtil.nowMinutesOfDay()
                nowMillis = System.currentTimeMillis()
                if (skipNextAutoJump) {
                    skipNextAutoJump = false
                } else {
                    resumeTrigger++
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val openPdf = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { vm.importPdf(it) } }
    val launchPdfPicker: () -> Unit = {
        skipNextAutoJump = true
        openPdf.launch(arrayOf("application/pdf"))
    }

    var showTermPrompt by remember { mutableStateOf(false) }

    LaunchedEffect(importState) {
        when (val s = importState) {
            is ImportState.Done -> {
                val needTermStart = meta?.termStartEpochDay == null
                vm.consumeImportState()
                if (needTermStart) showTermPrompt = true
                snackbarHostState.showSnackbar("导入成功：共 ${s.count} 门课程")
            }
            is ImportState.Error -> {
                vm.consumeImportState()
                snackbarHostState.showSnackbar("导入失败：${s.message}")
            }
            else -> {}
        }
    }

    val maxWeek = remember(courses) {
        maxOf(MIN_WEEKS, courses.maxOfOrNull { it.weekEnd } ?: 0)
    }
    val currentWeek = remember(meta?.termStartEpochDay, maxWeek, today) {
        DateUtil.currentWeekOf(meta?.termStartEpochDay, maxWeek, today)
    }

    var detailCourse by remember { mutableStateOf<Course?>(null) }
    var conflictEntries by remember { mutableStateOf<List<GridEntry>?>(null) }
    var editingCourse by remember { mutableStateOf<Course?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Course?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showAgenda by remember { mutableStateOf(false) }
    var agendaEditRequest by remember { mutableStateOf<Long?>(null) }
    var selectedWeekForAdd by remember { mutableIntStateOf(currentWeek ?: 1) }

    // 角标只计「启用且仍有后续提醒」的日程，排除已过期的仅一次日程
    val activeAgendaCount = remember(agenda, meta?.termStartEpochDay, nowMillis) {
        agenda.count { item ->
            item.enabled && AgendaTime.nextOccurrenceMillis(item, meta?.termStartEpochDay, nowMillis) != null
        }
    }

    val otherCourses = remember(courses) { courses.filter { it.isOther } }
    val gridCourses = remember(courses) { courses.filter { !it.isOther } }

    if (showAgenda) {
        AgendaScreen(
            items = agenda,
            termStart = meta?.termStartEpochDay,
            initialEditId = agendaEditRequest,
            onSave = vm::saveAgenda,
            onDelete = vm::deleteAgenda,
            onToggle = vm::toggleAgenda,
            onDismiss = {
                showAgenda = false
                agendaEditRequest = null
            },
        )
        return
    }

    val addWeekStart = DateUtil.weekStartOf(meta?.termStartEpochDay, selectedWeekForAdd, today)
    val todayInSelectedWeekForAdd = today in addWeekStart..(addWeekStart + 6)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            when {
                !loaded -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                gridCourses.isEmpty() && otherCourses.isEmpty() -> {
                    EmptyScheduleState(
                        agendaCount = activeAgendaCount,
                        onImportPdf = launchPdfPicker,
                        onAddManual = {
                            editingCourse = null
                            showEditor = true
                        },
                        onAgenda = { showAgenda = true },
                    )
                }

                else -> {
                    // 数据加载完成后再创建 PagerState，首帧直接落在当周课程（零闪烁）
                    val pagerState = rememberPagerState(
                        initialPage = ((currentWeek ?: 1) - 1).coerceIn(0, maxWeek - 1),
                        pageCount = { maxWeek },
                    )
                    val selectedWeek = pagerState.currentPage + 1
                    LaunchedEffect(selectedWeek) {
                        selectedWeekForAdd = selectedWeek
                    }
                    // 每次重新进入 App 或修改开学日期/跨周时，自动定位到当周课程
                    LaunchedEffect(currentWeek, resumeTrigger) {
                        if (currentWeek != null) {
                            val target = (currentWeek - 1).coerceIn(0, maxWeek - 1)
                            if (pagerState.currentPage != target) {
                                pagerState.scrollToPage(target)
                            }
                        }
                    }

                    val selectedWeekStart = DateUtil.weekStartOf(meta?.termStartEpochDay, selectedWeek, today)
                    val todayInSelectedWeek = today in selectedWeekStart..(selectedWeekStart + 6)

                    Column(Modifier.fillMaxSize()) {
                        ScheduleHeader(
                            week = selectedWeek,
                            currentWeek = currentWeek,
                            todayDow = todayDow,
                            today = today,
                            weekStart = selectedWeekStart,
                            todayInSelectedWeek = todayInSelectedWeek,
                            importing = importState is ImportState.Parsing,
                            canPrev = pagerState.currentPage > 0,
                            canNext = pagerState.currentPage < maxWeek - 1,
                            agendaCount = activeAgendaCount,
                            onPrevWeek = {
                                scope.launch {
                                    pagerState.animateScrollToPage(
                                        (pagerState.currentPage - 1).coerceAtLeast(0)
                                    )
                                }
                            },
                            onNextWeek = {
                                scope.launch {
                                    pagerState.animateScrollToPage(
                                        (pagerState.currentPage + 1).coerceAtMost(maxWeek - 1)
                                    )
                                }
                            },
                            onBackToCurrentWeek = {
                                val target = ((currentWeek ?: 1) - 1).coerceIn(0, maxWeek - 1)
                                scope.launch { pagerState.animateScrollToPage(target) }
                            },
                            onAgenda = { showAgenda = true },
                            onAdd = {
                                editingCourse = null
                                showEditor = true
                            },
                            onSettings = { showSettings = true },
                        )

                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.weight(1f),
                        ) { page ->
                            val weekNum = page + 1
                            val wkStart = DateUtil.weekStartOf(meta?.termStartEpochDay, weekNum, today)
                            val isTodayWeek = today in wkStart..(wkStart + 6)
                            TimetableGrid(
                                courses = gridCourses,
                                agenda = agenda,
                                selectedWeek = weekNum,
                                currentWeek = currentWeek,
                                termStart = meta?.termStartEpochDay,
                                weekStart = wkStart,
                                today = today,
                                todayDow = todayDow,
                                todayInSelectedWeek = isTodayWeek,
                                nowMinutes = nowMinutes,
                                onCourseClick = { detailCourse = it },
                                onAgendaClick = { item ->
                                    agendaEditRequest = item.id
                                    showAgenda = true
                                },
                                onConflictClick = { entries -> conflictEntries = entries },
                            )
                        }
                    }
                }
            }
        }
    }

    // 冲突选择 BottomSheet
    conflictEntries?.let { entries ->
        SlotConflictSheet(
            entries = entries,
            onSelectCourse = { c ->
                conflictEntries = null
                detailCourse = c
            },
            onSelectAgenda = { item ->
                conflictEntries = null
                agendaEditRequest = item.id
                showAgenda = true
            },
            onDismiss = { conflictEntries = null },
        )
    }

    // 课程详情 BottomSheet
    detailCourse?.let { c ->
        CourseDetailSheet(
            course = c,
            onEdit = {
                detailCourse = null
                editingCourse = c
                showEditor = true
            },
            onDelete = {
                detailCourse = null
                confirmDelete = c
            },
            onDismiss = { detailCourse = null },
        )
    }

    // 添加 / 编辑课程 BottomSheet
    if (showEditor) {
        CourseEditSheet(
            initial = editingCourse,
            defaultDay = if (todayInSelectedWeekForAdd) todayDow else 1,
            onSave = { saved ->
                vm.saveCourse(saved)
                showEditor = false
                editingCourse = null
            },
            onDismiss = {
                showEditor = false
                editingCourse = null
            },
        )
    }

    // 删除单门课程确认
    confirmDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("删除课程") },
            text = { Text("确定要删除「${c.name}」吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteCourse(c)
                        confirmDelete = null
                    }
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("取消") }
            },
        )
    }

    // 设置 BottomSheet
    if (showSettings) {
        SettingsSheet(
            meta = meta,
            otherCourses = otherCourses,
            onOpenAgenda = {
                showSettings = false
                showAgenda = true
            },
            onPickTermStart = {
                showSettings = false
                showDatePicker = true
            },
            onReimportPdf = {
                showSettings = false
                launchPdfPicker()
            },
            onClearAll = {
                showSettings = false
                showClearConfirm = true
            },
            onDismiss = { showSettings = false },
        )
    }

    // 清空课表确认
    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空全部课程") },
            text = { Text("将清除所有已导入与手动添加的课程，自定义日程会被保留。确定继续吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.clearAll()
                        showClearConfirm = false
                    }
                ) {
                    Text("清空", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            },
        )
    }

    // 导入后引导设置开学日期
    if (showTermPrompt) {
        AlertDialog(
            onDismissRequest = { showTermPrompt = false },
            title = { Text("设置开学日期") },
            text = { Text("设置第 1 周的日期后，课表才能准确判断当前第几周以及单双周课程。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showTermPrompt = false
                        showDatePicker = true
                    }
                ) {
                    Text("现在设置")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTermPrompt = false }) { Text("稍后") }
            },
        )
    }

    // 开学日期选择弹窗（自动对齐周一）
    if (showDatePicker) {
        TermStartDateDialog(
            initialEpochDay = meta?.termStartEpochDay,
            onSelect = { mondayEpochDay ->
                vm.setTermStart(mondayEpochDay)
                scope.launch {
                    snackbarHostState.showSnackbar("已设置第 1 周周一：${DateUtil.formatYmd(mondayEpochDay)}")
                }
            },
            onDismiss = { showDatePicker = false },
        )
    }
}
