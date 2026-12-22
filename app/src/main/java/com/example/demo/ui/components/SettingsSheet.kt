package com.example.demo.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.demo.data.Course
import com.example.demo.data.DateUtil
import com.example.demo.data.ScheduleMeta

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    meta: ScheduleMeta?,
    otherCourses: List<Course>,
    onOpenAgenda: () -> Unit,
    onPickTermStart: () -> Unit,
    onReimportPdf: () -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val versionName = runCatching {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
    }.getOrNull() ?: "1.0"
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "设置与课表管理",
                style = MaterialTheme.typography.titleLarge,
                color = cs.onSurface,
            )

            // 核心操作分组
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = cs.surface,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsActionRow(
                        title = "开学日期（第 1 周周一）",
                        subtitle = meta?.termStartEpochDay?.let { DateUtil.formatYmd(DateUtil.mondayOf(it)) } ?: "未设置（点击设置）",
                        actionText = "修改",
                        onClick = onPickTermStart,
                    )
                    HorizontalDivider(color = cs.outlineVariant, thickness = 0.6.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsActionRow(
                        title = "自定义日程与铃声提醒",
                        subtitle = "独立管理日程、单双周与响铃",
                        actionText = "进入",
                        onClick = onOpenAgenda,
                    )
                    HorizontalDivider(color = cs.outlineVariant, thickness = 0.6.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsActionRow(
                        title = "重新导入课表 PDF",
                        subtitle = "支持正方教务「班级课表」与「个人课表」",
                        actionText = "选择",
                        onClick = onReimportPdf,
                    )
                }
            }

            // 其他课程（无固定节次）展示区
            if (otherCourses.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surface,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "其他课程（无固定节次 · ${otherCourses.size} 门）",
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface,
                        )
                        otherCourses.forEach { c ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = c.displayTitle(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = cs.onSurface,
                                )
                                val detail = listOfNotNull(
                                    c.teacher.takeIf { it.isNotBlank() },
                                    if (c.weekStart > 0) "第 ${c.weekStart}-${c.weekEnd} 周" else null,
                                    c.totalWeeks?.let { "共 ${it} 周" },
                                ).joinToString(" · ")
                                if (detail.isNotBlank()) {
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = cs.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 导入元信息
            val metaRows = buildList {
                meta?.semester?.takeIf { it.isNotBlank() }?.let { add("学期" to it) }
                meta?.className?.takeIf { it.isNotBlank() }?.let { add("班级 / 课表" to it) }
                meta?.major?.takeIf { it.isNotBlank() }?.let { add("专业" to it) }
                meta?.studentId?.takeIf { it.isNotBlank() }?.let { add("学号" to it) }
                meta?.printTime?.takeIf { it.isNotBlank() }?.let { add("导出时间" to it) }
            }
            if (metaRows.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surface,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        metaRows.forEach { (k, v) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(k, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                                Text(v, style = MaterialTheme.typography.labelMedium, color = cs.onSurface)
                            }
                        }
                    }
                }
            }

            // 危险操作
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.errorContainer.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClearAll),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "清空全部课程",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.error,
                        )
                        Text(
                            text = "仅清空课表，自定义日程会被保留",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onErrorContainer.copy(alpha = 0.8f),
                        )
                    }
                    Text("清空", color = cs.error, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }

            Text(
                text = "狮课表 · v$versionName 正式版 · 纯本地零联网",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    actionText: String,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = titleColor,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurfaceVariant,
            )
        }
        Text(
            text = actionText,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = cs.primary,
        )
    }
}

/** 开学日期选择器：选择任意日期都会自动对齐到该周周一，避免周几错位 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermStartDateDialog(
    initialEpochDay: Long?,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val initMillis = (initialEpochDay ?: DateUtil.mondayOf(DateUtil.today())) * 86_400_000L
    val state = rememberDatePickerState(initialSelectedDateMillis = initMillis)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val ms = state.selectedDateMillis
                    if (ms != null) {
                        val pickedEpochDay = Math.floorDiv(ms, 86_400_000L)
                        onSelect(DateUtil.mondayOf(pickedEpochDay))
                    }
                    onDismiss()
                }
            ) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    ) {
        DatePicker(
            state = state,
            title = {
                Text(
                    text = "选择第 1 周任意一天（将自动对齐到周一）",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp),
                )
            },
        )
    }
}
