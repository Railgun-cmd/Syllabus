package com.example.demo.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.demo.data.AgendaItem
import com.example.demo.data.AgendaRepeat
import com.example.demo.data.AgendaTime
import com.example.demo.data.DateUtil
import com.example.demo.notify.AgendaScheduler
import kotlinx.coroutines.delay
import java.util.Locale

private val AGENDA_DAYS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private val DURATION_OPTIONS = listOf(30, 60, 90, 120)
private val QUICK_TIMES = listOf(8 * 60 to "08:00", 12 * 60 to "12:00", 18 * 60 to "18:00", 20 * 60 to "20:00")

/** 独立日程管理页（现代学院纸感风格 + BottomSheet 编辑器） */
@Composable
fun AgendaScreen(
    items: List<AgendaItem>,
    termStart: Long?,
    initialEditId: Long?,
    onSave: (AgendaItem) -> Unit,
    onDelete: (Long) -> Unit,
    onToggle: (Long, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)

    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(ctx).areNotificationsEnabled())
    }
    var canExactAlarm by remember {
        mutableStateOf(AgendaScheduler.canScheduleExact(ctx))
    }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsEnabled = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
                canExactAlarm = AgendaScheduler.canScheduleExact(ctx)
                nowMillis = System.currentTimeMillis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var editingItem by remember { mutableStateOf<AgendaItem?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<AgendaItem?>(null) }

    LaunchedEffect(initialEditId, items) {
        if (initialEditId != null) {
            items.firstOrNull { it.id == initialEditId }?.let { found ->
                editingItem = found
                showEditor = true
            }
        }
    }

    val sortedItems = remember(items, termStart, nowMillis) {
        items.sortedWith(
            compareByDescending<AgendaItem> {
                it.enabled && AgendaTime.nextOccurrenceMillis(it, termStart, nowMillis) != null
            }.thenBy {
                AgendaTime.nextOccurrenceMillis(it, termStart, nowMillis) ?: Long.MAX_VALUE
            }.thenBy { it.minuteOfDay }
                .thenBy { it.title }
        )
    }

    val activeCount = remember(items, termStart, nowMillis) {
        items.count { it.enabled && AgendaTime.nextOccurrenceMillis(it, termStart, nowMillis) != null }
    }

    Scaffold(
        containerColor = cs.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            // 顶部栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cs.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(cs.surfaceContainerLow)
                        .border(0.8.dp, cs.outlineVariant, RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("‹", fontSize = 22.sp, color = cs.onSurface)
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "我的日程",
                        style = MaterialTheme.typography.titleLarge,
                        color = cs.onSurface,
                    )
                    Text(
                        text = "$activeCount 条进行中 · 共 ${items.size} 条",
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant,
                    )
                }

                Button(
                    onClick = {
                        editingItem = null
                        showEditor = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text("+ 新建", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }

            HorizontalDivider(color = cs.outlineVariant, thickness = 0.8.dp)

            // 权限提示条
            if (!notificationsEnabled || !canExactAlarm) {
                PermissionWarningBanner(
                    notificationsEnabled = notificationsEnabled,
                    canExactAlarm = canExactAlarm,
                    onOpenNotifySettings = {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { ctx.startActivity(intent) }
                    },
                    onRequestExactAlarm = { AgendaScheduler.requestExactAlarmPermission(ctx) },
                )
            }

            if (sortedItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "还没有自定义日程",
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "支持任意分钟提醒、单双周重复与自定义铃声，并会同步显示在课表与桌面小组件中。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(18.dp))
                        FilledTonalButton(
                            onClick = {
                                editingItem = null
                                showEditor = true
                            },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("创建第一条日程", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(sortedItems, key = { it.id }) { item ->
                        AgendaListCard(
                            item = item,
                            termStart = termStart,
                            nowMillis = nowMillis,
                            onClick = {
                                editingItem = item
                                showEditor = true
                            },
                            onToggle = { enabled -> onToggle(item.id, enabled) },
                            onDelete = { confirmDelete = item },
                        )
                    }
                }
            }
        }
    }

    if (showEditor) {
        AgendaEditorSheet(
            initial = editingItem,
            termStart = termStart,
            onSave = { saved ->
                onSave(saved)
                showEditor = false
                editingItem = null
            },
            onDismiss = {
                showEditor = false
                editingItem = null
            },
        )
    }

    confirmDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("删除日程") },
            text = { Text("确定要删除「${item.title}」并取消其闹钟吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(item.id)
                        confirmDelete = null
                    }
                ) {
                    Text("删除", color = cs.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun PermissionWarningBanner(
    notificationsEnabled: Boolean,
    canExactAlarm: Boolean,
    onOpenNotifySettings: () -> Unit,
    onRequestExactAlarm: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        color = cs.errorContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "为确保准点响铃，请开启以下系统权限",
                style = MaterialTheme.typography.titleMedium,
                color = cs.onErrorContainer,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!notificationsEnabled) {
                    FilledTonalButton(
                        onClick = onOpenNotifySettings,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("开启通知权限", fontSize = 12.sp)
                    }
                }
                if (!canExactAlarm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    FilledTonalButton(
                        onClick = onRequestExactAlarm,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("开启精确闹钟", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AgendaListCard(
    item: AgendaItem,
    termStart: Long?,
    nowMillis: Long,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val nextMillis = remember(item, termStart, nowMillis) {
        AgendaTime.nextOccurrenceMillis(item, termStart, nowMillis)
    }
    val nextDay = remember(nextMillis) { nextMillis?.let(DateUtil::epochDayOf) }
    val displayDay = nextDay ?: item.startEpochDay
    val isActive = item.enabled && nextMillis != null

    val endM = item.endMinuteOfDay
    val endLabel = String.format(Locale.CHINA, "%02d:%02d", (endM / 60).coerceAtMost(23), endM % 60)
    val repeatDetail = when (item.repeat) {
        AgendaRepeat.ONCE -> "仅一次"
        AgendaRepeat.WEEKLY -> "每周${AGENDA_DAYS[item.dayOfWeek - 1]}"
        AgendaRepeat.ODD -> "单周${AGENDA_DAYS[item.dayOfWeek - 1]}"
        AgendaRepeat.EVEN -> "双周${AGENDA_DAYS[item.dayOfWeek - 1]}"
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = cs.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .border(0.8.dp, cs.outlineVariant, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 左侧日历胶囊块
            Column(
                modifier = Modifier
                    .width(54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isActive) cs.secondaryContainer else cs.surfaceContainer)
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "${DateUtil.monthOf(displayDay)}月",
                    fontSize = 10.sp,
                    color = if (isActive) cs.secondary else cs.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "${DateUtil.dayOfMonthOf(displayDay)}",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isActive) cs.onSecondaryContainer else cs.onSurfaceVariant,
                )
                Text(
                    text = AGENDA_DAYS[DateUtil.dowOf(displayDay) - 1],
                    fontSize = 10.sp,
                    color = if (isActive) cs.secondary else cs.onSurfaceVariant,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isActive) cs.onSurface else cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${item.timeLabel}–$endLabel · $repeatDetail",
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant,
                )
                val statusText = when {
                    !item.enabled -> "已暂停"
                    nextDay != null -> "下次 ${DateUtil.formatMd(nextDay)} ${item.timeLabel}"
                    else -> "已结束"
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (isActive) cs.primary else cs.onSurfaceVariant,
                )
                if (item.note.isNotBlank()) {
                    Text(
                        text = item.note,
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (item.ringtone.isBlank()) "默认铃声" else "自定义铃声",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant.copy(alpha = 0.8f),
                    )
                    Text(
                        text = "删除",
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.error,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onDelete)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            Switch(
                checked = item.enabled,
                onCheckedChange = onToggle,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AgendaEditorSheet(
    initial: AgendaItem?,
    termStart: Long?,
    onSave: (AgendaItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // 退出编辑器时自动停止试听，防止音频泄漏
    DisposableEffect(Unit) {
        onDispose { AgendaScheduler.stopPreview() }
    }

    var title by remember(initial) { mutableStateOf(initial?.title ?: "") }
    var note by remember(initial) { mutableStateOf(initial?.note ?: "") }
    var startEpochDay by remember(initial) { mutableLongStateOf(initial?.startEpochDay ?: DateUtil.today()) }
    var minuteOfDay by remember(initial) {
        mutableIntStateOf(
            initial?.minuteOfDay ?: ((DateUtil.nowMinutesOfDay() + 10) % AgendaTime.MINUTES_PER_DAY)
        )
    }
    var durationMinutes by remember(initial) { mutableIntStateOf(initial?.durationMinutes ?: 60) }
    var repeat by remember(initial) { mutableStateOf(initial?.repeat ?: AgendaRepeat.ONCE) }
    var ringtone by remember(initial) { mutableStateOf(initial?.ringtone ?: "") }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // 实时时钟 key，避免弹窗停留超时后误存已过期的仅一次日程
    var liveNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(10_000L)
            liveNow = System.currentTimeMillis()
        }
    }

    val ringtonePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val picked: Uri? = res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            ringtone = picked?.toString() ?: ""
        }
    }

    val ringtoneName = remember(ringtone) {
        if (ringtone.isBlank()) {
            "系统默认闹钟铃声"
        } else {
            runCatching {
                RingtoneManager.getRingtone(ctx, Uri.parse(ringtone))?.getTitle(ctx)
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "已选自定义铃声"
        }
    }

    val candidate = AgendaItem(
        id = initial?.id ?: 0L,
        title = title,
        note = note,
        startEpochDay = startEpochDay,
        minuteOfDay = minuteOfDay,
        durationMinutes = durationMinutes,
        repeat = repeat,
        enabled = true,
        ringtone = ringtone,
    )
    val previewNormalized = remember(candidate, termStart, liveNow) {
        AgendaTime.normalizeForSave(candidate, termStart, liveNow)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (initial == null) "新建日程" else "编辑日程",
                style = MaterialTheme.typography.titleLarge,
                color = cs.onSurface,
            )

            OutlinedTextField(
                value = title,
                onValueChange = { title = it; errorMsg = null },
                label = { Text("日程标题 *") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("备注（选填）") },
                maxLines = 2,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            // 日期与精确时间
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(12.dp),
                    color = cs.surface,
                    modifier = Modifier
                        .weight(1.2f)
                        .border(0.8.dp, cs.outline, RoundedCornerShape(12.dp)),
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text("日期", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        Spacer(Modifier.height(2.dp))
                        val dow = AGENDA_DAYS[DateUtil.dowOf(startEpochDay) - 1]
                        Text(
                            text = "${DateUtil.formatMd(startEpochDay)} $dow",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Surface(
                    onClick = { showTimePicker = true },
                    shape = RoundedCornerShape(12.dp),
                    color = cs.surface,
                    modifier = Modifier
                        .weight(1f)
                        .border(0.8.dp, cs.outline, RoundedCornerShape(12.dp)),
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text("提醒时间", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = String.format(Locale.CHINA, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.primary,
                        )
                    }
                }
            }

            // 重复方式（FlowRow 防窄屏裁切）
            Text("重复周期", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AgendaRepeat.entries.forEach { mode ->
                    FilterChip(
                        selected = repeat == mode,
                        onClick = { repeat = mode; errorMsg = null },
                        label = { Text(mode.label, fontSize = 12.sp) },
                    )
                }
            }

            // 课表显示时长
            Text("课表显示时长", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DURATION_OPTIONS.forEach { mins ->
                    FilterChip(
                        selected = durationMinutes == mins,
                        onClick = { durationMinutes = mins },
                        label = { Text(AgendaTime.durationLabel(mins), fontSize = 12.sp) },
                    )
                }
            }

            // 铃声选择 + 试听
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "选择提醒铃声")
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                    if (ringtone.isNotBlank()) {
                                        putExtra(
                                            RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                            Uri.parse(ringtone),
                                        )
                                    }
                                }
                                ringtonePicker.launch(intent)
                            },
                    ) {
                        Text("提醒铃声", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        Text(
                            text = ringtoneName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(onClick = { AgendaScheduler.playPreview(ctx, ringtone) }) {
                        Text("试听")
                    }
                }
            }

            // 首次提醒时间实时预览
            val previewText = if (previewNormalized != null) {
                val wkHint = AgendaTime.weekHint(previewNormalized.startEpochDay, termStart)
                val suffix = if (wkHint != null) " · $wkHint" else ""
                "下次响铃：${DateUtil.formatMd(previewNormalized.startEpochDay)} ${AGENDA_DAYS[previewNormalized.dayOfWeek - 1]} ${previewNormalized.timeLabel}$suffix"
            } else if (title.isBlank()) {
                "填写标题后自动计算首次提醒时间"
            } else {
                "所选时间已过期，请调整日期或时间"
            }
            Text(
                text = previewText,
                style = MaterialTheme.typography.labelMedium,
                color = if (previewNormalized != null) cs.primary else cs.error,
            )

            errorMsg?.let {
                Text(it, color = cs.error, style = MaterialTheme.typography.bodyMedium)
            }

            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("取消")
                }
                Button(
                    onClick = {
                        val now = System.currentTimeMillis()
                        val normalized = AgendaTime.normalizeForSave(candidate, termStart, now)
                        if (title.trim().isEmpty()) {
                            errorMsg = "请输入日程标题"
                            return@Button
                        }
                        if (normalized == null) {
                            errorMsg = "提醒时间已过，请选择未来的日期或时间"
                            return@Button
                        }
                        AgendaScheduler.stopPreview()
                        // 保存即启用，避免编辑暂停日程后无声保存却不响铃的困惑
                        onSave(normalized.copy(enabled = true))
                    },
                    modifier = Modifier.weight(1.4f).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        text = if (initial != null && !initial.enabled) "保存并启用" else "保存日程",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = startEpochDay * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { ms ->
                            startEpochDay = Math.floorDiv(ms, 86_400_000L)
                        }
                        showDatePicker = false
                    }
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("取消") }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showTimePicker) {
        AgendaTimePickerDialog(
            initialMinuteOfDay = minuteOfDay,
            onConfirm = { m ->
                minuteOfDay = m
                showTimePicker = false
            },
            onDismiss = { showTimePicker = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AgendaTimePickerDialog(
    initialMinuteOfDay: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var hour by remember { mutableIntStateOf((initialMinuteOfDay / 60).coerceIn(0, 23)) }
    var minute by remember { mutableIntStateOf((initialMinuteOfDay % 60).coerceIn(0, 59)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择精确时间") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = String.format(Locale.CHINA, "%02d:%02d", hour, minute),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TimeUnitStepper(
                        label = "小时",
                        value = hour,
                        onMinus = { hour = (hour + 23) % 24 },
                        onPlus = { hour = (hour + 1) % 24 },
                        modifier = Modifier.weight(1f),
                    )
                    TimeUnitStepper(
                        label = "分钟",
                        value = minute,
                        onMinus = { minute = (minute + 59) % 60 },
                        onPlus = { minute = (minute + 1) % 60 },
                        modifier = Modifier.weight(1f),
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    QUICK_TIMES.forEach { (m, label) ->
                        FilterChip(
                            selected = hour * 60 + minute == m,
                            onClick = {
                                hour = m / 60
                                minute = m % 60
                            },
                            label = { Text(label, fontSize = 12.sp) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(hour * 60 + minute) }) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun TimeUnitStepper(
    label: String,
    value: Int,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(
                onClick = onMinus,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(36.dp),
            ) { Text("−", fontSize = 18.sp) }
            Text(
                text = String.format(Locale.CHINA, "%02d", value),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(30.dp),
                textAlign = TextAlign.Center,
            )
            OutlinedButton(
                onClick = onPlus,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(36.dp),
            ) { Text("+", fontSize = 18.sp) }
        }
    }
}
