package com.example.demo.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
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
import java.util.Calendar
import java.util.Locale

private val WEEKDAY_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private val DURATION_OPTIONS = listOf(30, 60, 90, 120)

/**
 * 独立的日程页：
 * - 顶部栏「日程」图标 / 空课表页按钮进入；
 * - 列表内可编辑、暂停、删除；
 * - 新建/编辑弹窗支持任意日期、任意分钟、单双周和铃声；
 * - 不依赖已导入的课表，没有开学日期也能用。
 */
@Composable
fun AgendaScreen(
    items: List<AgendaItem>,
    termStart: Long?,
    initialEditId: Long? = null,
    onSave: (AgendaItem) -> Unit,
    onDelete: (Long) -> Unit,
    onToggle: (Long, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    BackHandler(onBack = onDismiss)

    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AgendaItem?>(null) }
    var deleteTarget by remember { mutableStateOf<AgendaItem?>(null) }
    var initialHandled by remember(initialEditId) { mutableStateOf(false) }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            now = System.currentTimeMillis()
        }
    }

    // 从课表里的日程块点进来：直接打开对应日程的编辑框
    LaunchedEffect(initialEditId, items) {
        if (!initialHandled && initialEditId != null) {
            items.firstOrNull { it.id == initialEditId }?.let { item ->
                editing = item
                showEditor = true
                initialHandled = true
            }
        }
    }

    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(ctx).areNotificationsEnabled())
    }
    var exactEnabled by remember { mutableStateOf(AgendaScheduler.canScheduleExact(ctx)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsEnabled = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
                exactEnabled = AgendaScheduler.canScheduleExact(ctx)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val enabledCount = items.count { it.enabled }
    val sorted = remember(items, termStart, now) {
        items.sortedWith(
            compareBy<AgendaItem>(
                { !it.enabled },
                { AgendaTime.nextOccurrenceMillis(it, termStart, now) ?: Long.MAX_VALUE },
                { it.minuteOfDay },
                { it.title },
            )
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        AgendaTopBar(
            enabledCount = enabledCount,
            totalCount = items.size,
            onBack = onDismiss,
            onAdd = {
                editing = null
                showEditor = true
            },
        )

        if (!notificationsEnabled || !exactEnabled) {
            PermissionBanner(
                notificationsEnabled = notificationsEnabled,
                exactEnabled = exactEnabled,
                onOpenNotificationSettings = { openNotificationSettings(ctx) },
                onRequestExactAlarm = { AgendaScheduler.requestExactAlarmPermission(ctx) },
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

        if (items.isEmpty()) {
            EmptyAgendaState(
                onAdd = {
                    editing = null
                    showEditor = true
                },
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
            ) {
                item {
                    Text(
                        "全部日程 · 点击卡片编辑",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                    )
                }
                items(sorted, key = { it.id }) { item ->
                    AgendaCard(
                        item = item,
                        termStart = termStart,
                        now = now,
                        onEdit = {
                            editing = item
                            showEditor = true
                        },
                        onToggle = { enabled -> onToggle(item.id, enabled) },
                        onDelete = { deleteTarget = item },
                    )
                }
            }
        }
    }

    if (showEditor) {
        AgendaEditorDialog(
            initial = editing,
            termStart = termStart,
            onDismiss = {
                showEditor = false
                editing = null
            },
            onSave = { item ->
                onSave(item)
                showEditor = false
                editing = null
            },
        )
    }

    deleteTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除日程") },
            text = { Text("确定删除「${item.title}」吗？删除后不会再提醒。") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(item.id)
                    deleteTarget = null
                }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun AgendaTopBar(
    enabledCount: Int,
    totalCount: Int,
    onBack: () -> Unit,
    onAdd: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = onBack,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text("←", fontSize = 22.sp)
        }
        Column(Modifier.weight(1f)) {
            Text("我的日程", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                "$enabledCount 条启用 · $totalCount 条日程",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Button(
            onClick = onAdd,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text("＋ 新建", fontSize = 13.sp)
        }
    }
}

@Composable
private fun PermissionBanner(
    notificationsEnabled: Boolean,
    exactEnabled: Boolean,
    onOpenNotificationSettings: () -> Unit,
    onRequestExactAlarm: () -> Unit,
) {
    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                "让提醒准时响起",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            if (!notificationsEnabled) {
                Text(
                    "· 通知权限未开启，到点不会弹出提醒",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            if (!exactEnabled) {
                Text(
                    "· 精确闹钟未开启，提醒可能延迟几分钟",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!notificationsEnabled) {
                    TextButton(onClick = onOpenNotificationSettings) { Text("开启通知") }
                }
                if (!exactEnabled) {
                    TextButton(onClick = onRequestExactAlarm) { Text("允许精确提醒") }
                }
            }
        }
    }
}

@Composable
private fun EmptyAgendaState(onAdd: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("🗓", fontSize = 52.sp)
        Spacer(Modifier.height(10.dp))
        Text("还没有日程", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            "自定义提醒时间、单双周和铃声\n到点会像闹钟一样提醒你",
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        Button(onClick = onAdd) { Text("新建第一条日程") }
    }
}

@Composable
private fun AgendaCard(
    item: AgendaItem,
    termStart: Long?,
    now: Long,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val next = remember(item, termStart, now) {
        AgendaTime.nextOccurrenceMillis(item, termStart, now)
    }
    val nextDay = next?.let { DateUtil.epochDayOf(it) } ?: item.startEpochDay
    val active = item.enabled
    val container = if (active) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
    }
    val textColor = if (active) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    }

    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 5.dp)
            .clickable(onClick = onEdit),
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            DateBadge(epochDay = nextDay, active = active)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${formatTime(item.minuteOfDay)}-${formatTime(item.endMinuteOfDay)} · " +
                        repeatLabel(item, termStart),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    when {
                        !active && item.repeat == AgendaRepeat.ONCE -> "已提醒"
                        !active -> "已暂停"
                        next == null -> "已结束"
                        else -> "下次 ${formatDate(DateUtil.epochDayOf(next))} ${item.timeLabel}"
                    },
                    fontSize = 11.sp,
                    color = if (active) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                )
                if (item.note.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        item.note,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (item.ringtone.isBlank()) "默认铃声" else "自定义铃声",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = onDelete,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text("删除", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Switch(
                checked = item.enabled,
                onCheckedChange = onToggle,
                modifier = Modifier
                    .padding(start = 4.dp, top = 2.dp)
                    .semantics {
                        contentDescription = if (item.enabled) "暂停${item.title}" else "启用${item.title}"
                    },
            )
        }
    }
}

@Composable
private fun DateBadge(epochDay: Long, active: Boolean) {
    val cal = remember(epochDay) { DateUtil.calOf(epochDay) }
    val background = if (active) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val foreground = if (active) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        Modifier
            .width(52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("${cal.get(Calendar.MONTH) + 1}月", fontSize = 9.sp, color = foreground)
        Text(
            "${cal.get(Calendar.DAY_OF_MONTH)}",
            fontSize = 20.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Bold,
            color = foreground,
        )
        Text(WEEKDAY_NAMES[DateUtil.dowOf(epochDay) - 1], fontSize = 9.sp, color = foreground)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgendaEditorDialog(
    initial: AgendaItem?,
    termStart: Long?,
    onDismiss: () -> Unit,
    onSave: (AgendaItem) -> Unit,
) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var dateEpochDay by remember { mutableLongStateOf(initial?.startEpochDay ?: DateUtil.today()) }
    var minuteOfDay by remember { mutableIntStateOf(initial?.minuteOfDay ?: 8 * 60) }
    var duration by remember { mutableIntStateOf(initial?.durationMinutes ?: 60) }
    var repeat by remember { mutableStateOf(initial?.repeat ?: AgendaRepeat.ONCE) }
    var ringtone by remember { mutableStateOf(initial?.ringtone ?: "") }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val ringtonePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            ringtone = uri?.toString() ?: ""
        }
    }

    val ringtoneTitle = remember(ringtone) {
        if (ringtone.isBlank()) {
            "默认闹钟铃声"
        } else {
            runCatching {
                RingtoneManager.getRingtone(ctx, Uri.parse(ringtone))?.getTitle(ctx)
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "自定义铃声"
        }
    }

    val candidate = AgendaItem(
        id = initial?.id ?: 0L,
        title = title.ifBlank { "新日程" },
        note = note,
        startEpochDay = dateEpochDay,
        minuteOfDay = minuteOfDay,
        durationMinutes = duration,
        repeat = repeat,
        ringtone = ringtone,
    )
    val normalized = remember(candidate, termStart) {
        AgendaTime.normalizeForSave(candidate, termStart, System.currentTimeMillis())
    }
    val error = when {
        title.isBlank() -> "请填写日程标题"
        normalized == null && repeat == AgendaRepeat.ONCE -> "提醒时间已过，请选择未来时间"
        normalized == null -> "没有可用的未来提醒时间"
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (initial == null) "新建日程" else "编辑日程",
                fontWeight = FontWeight.Bold,
            )
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && normalized != null,
                onClick = {
                    normalized?.let {
                        onSave(
                            it.copy(
                                title = title.trim(),
                                note = note.trim(),
                                ringtone = ringtone,
                                enabled = initial?.enabled ?: true,
                            )
                        )
                    }
                },
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("日程标题（必填）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注（可选）") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Text(formatDate(dateEpochDay), fontSize = 12.sp, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { showTimePicker = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(formatTime(minuteOfDay), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    "时间可精确到任意分钟，不必落在某一节课上",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Text("重复", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        AgendaRepeat.ONCE to "仅一次",
                        AgendaRepeat.WEEKLY to "每周",
                        AgendaRepeat.ODD to "单周",
                        AgendaRepeat.EVEN to "双周",
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = repeat == value,
                            onClick = { repeat = value },
                            label = { Text(label, fontSize = 12.sp) },
                        )
                    }
                }

                Text("显示时长", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DURATION_OPTIONS.forEach { minutes ->
                        FilterChip(
                            selected = duration == minutes,
                            onClick = { duration = minutes },
                            label = { Text(AgendaTime.durationLabel(minutes), fontSize = 12.sp) },
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "铃声",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                putExtra(
                                    RingtoneManager.EXTRA_RINGTONE_TYPE,
                                    RingtoneManager.TYPE_ALARM,
                                )
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "选择日程铃声")
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                putExtra(
                                    RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                                )
                                if (ringtone.isNotBlank()) {
                                    putExtra(
                                        RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                        Uri.parse(ringtone),
                                    )
                                }
                            }
                            try {
                                ringtonePicker.launch(intent)
                            } catch (e: Exception) {
                                Toast.makeText(ctx, "系统铃声选择器不可用：${e.message}", Toast.LENGTH_SHORT).show()
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp),
                    ) {
                        Text(ringtoneTitle, fontSize = 12.sp, maxLines = 1)
                    }
                    TextButton(
                        onClick = { AgendaScheduler.playPreview(ctx, ringtone) },
                        contentPadding = PaddingValues(horizontal = 6.dp),
                    ) {
                        Text("试听", fontSize = 12.sp)
                    }
                }

                if (error != null) {
                    Text(
                        error,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (normalized != null) {
                    val firstDay = normalized.startEpochDay
                    val weekHint = AgendaTime.weekHint(firstDay, termStart)
                    val shifted = firstDay != dateEpochDay
                    val repeatText = when (normalized.repeat) {
                        AgendaRepeat.ONCE -> "仅提醒这一次"
                        AgendaRepeat.WEEKLY ->
                            "之后每周${WEEKDAY_NAMES[normalized.dayOfWeek - 1]}同一时间"
                        AgendaRepeat.ODD ->
                            "之后单周${WEEKDAY_NAMES[normalized.dayOfWeek - 1]}同一时间"
                        AgendaRepeat.EVEN ->
                            "之后双周${WEEKDAY_NAMES[normalized.dayOfWeek - 1]}同一时间"
                    }
                    Text(
                        buildString {
                            append("首次提醒：")
                            append(formatDateFull(firstDay))
                            append(" ")
                            append(formatTime(normalized.minuteOfDay))
                            append(" · ")
                            append(repeatText)
                            if (weekHint != null) {
                                append("（")
                                append(weekHint)
                                append("）")
                            }
                            if (shifted && normalized.repeat.isRepeating) {
                                append("\n所选时间已过或不匹配，已顺延到下一次")
                            } else if (normalized.repeat != AgendaRepeat.ONCE && termStart == null) {
                                append("\n未设置开学日期，单双周按起始周计算")
                            }
                        },
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
    )

    if (showDatePicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = dateEpochDay * 86_400_000L,
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        // DatePicker 返回 UTC 0 点，除以一天正好是 epochDay；不要再 +1
                        dateEpochDay = it / 86_400_000L
                    }
                    showDatePicker = false
                }) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("取消") }
            },
        ) {
            DatePicker(state = state, showModeToggle = false)
        }
    }

    if (showTimePicker) {
        AgendaTimePickerDialog(
            initialMinuteOfDay = minuteOfDay,
            onDismiss = { showTimePicker = false },
            onConfirm = {
                minuteOfDay = it
                showTimePicker = false
            },
        )
    }
}

/**
 * 自己做的时分输入框：
 * - 支持 00:00 - 23:59 任意分钟（自由时间）；
 * - 点击输入框自动全选，直接输入即可覆盖；
 * - 提供几个常用时间，少点几次。
 */
@Composable
private fun AgendaTimePickerDialog(
    initialMinuteOfDay: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    fun initialText(value: Int): TextFieldValue {
        val text = String.format(Locale.CHINA, "%02d", value)
        return TextFieldValue(text, selection = TextRange(0, text.length))
    }

    var hourValue by remember { mutableStateOf(initialText(initialMinuteOfDay / 60)) }
    var minuteValue by remember { mutableStateOf(initialText(initialMinuteOfDay % 60)) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择提醒时间") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = hourValue,
                        onValueChange = { new ->
                            val digits = new.text.filter { it.isDigit() }
                            val value = if (digits.length <= 2) digits else digits.takeLast(2)
                            hourValue = TextFieldValue(value, selection = TextRange(value.length))
                        },
                        label = { Text("时") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .width(96.dp)
                            .onFocusChanged { focus ->
                                if (focus.isFocused) {
                                    hourValue = hourValue.copy(
                                        selection = TextRange(0, hourValue.text.length)
                                    )
                                }
                            },
                    )
                    Text(" : ", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = minuteValue,
                        onValueChange = { new ->
                            val digits = new.text.filter { it.isDigit() }
                            val value = if (digits.length <= 2) digits else digits.takeLast(2)
                            minuteValue = TextFieldValue(value, selection = TextRange(value.length))
                        },
                        label = { Text("分") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .width(96.dp)
                            .onFocusChanged { focus ->
                                if (focus.isFocused) {
                                    minuteValue = minuteValue.copy(
                                        selection = TextRange(0, minuteValue.text.length)
                                    )
                                }
                            },
                    )
                }
                Text(
                    "可输入 00:00 - 23:59 的任意分钟，不必是整 5 分钟",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    listOf(8 * 60, 12 * 60, 18 * 60, 20 * 60).forEach { preset ->
                        TextButton(
                            onClick = {
                                hourValue = initialText(preset / 60)
                                minuteValue = initialText(preset % 60)
                                error = null
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp),
                        ) {
                            Text(formatTime(preset), fontSize = 12.sp)
                        }
                    }
                }
                if (error != null) {
                    Text(error!!, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val hour = hourValue.text.toIntOrNull()
                val minute = minuteValue.text.toIntOrNull()
                if (hour == null || hour !in 0..23 || minute == null || minute !in 0..59) {
                    error = "请输入 0-23 时、0-59 分"
                } else {
                    onConfirm(hour * 60 + minute)
                }
            }) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private fun repeatLabel(item: AgendaItem, termStart: Long?): String {
    val weekday = WEEKDAY_NAMES[item.dayOfWeek - 1]
    return when (item.repeat) {
        AgendaRepeat.ONCE -> "仅一次"
        AgendaRepeat.WEEKLY -> "每周$weekday"
        AgendaRepeat.ODD -> "单周$weekday" + if (termStart == null) "（按起始周）" else ""
        AgendaRepeat.EVEN -> "双周$weekday" + if (termStart == null) "（按起始周）" else ""
    }
}

private fun formatTime(minuteOfDay: Int): String {
    val m = minuteOfDay.coerceIn(0, 24 * 60)
    return String.format(Locale.CHINA, "%02d:%02d", m / 60, m % 60)
}

private fun formatDate(epochDay: Long): String {
    val cal = DateUtil.calOf(epochDay)
    return "${cal.get(Calendar.MONTH) + 1}月${cal.get(Calendar.DAY_OF_MONTH)}日 " +
        WEEKDAY_NAMES[DateUtil.dowOf(epochDay) - 1]
}

private fun formatDateFull(epochDay: Long): String {
    val cal = DateUtil.calOf(epochDay)
    return "${cal.get(Calendar.YEAR)}年${cal.get(Calendar.MONTH) + 1}月" +
        "${cal.get(Calendar.DAY_OF_MONTH)}日 " +
        WEEKDAY_NAMES[DateUtil.dowOf(epochDay) - 1]
}

private fun openNotificationSettings(ctx: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
    } else {
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${ctx.packageName}"),
        )
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(intent) }.onFailure {
        Toast.makeText(ctx, "打不开系统设置", Toast.LENGTH_SHORT).show()
    }
}
