package com.example.demo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.demo.data.AgendaItem
import com.example.demo.data.AgendaTime
import com.example.demo.data.ClassTime
import com.example.demo.data.Course
import com.example.demo.ui.theme.CoursePalette

private val DAY_FULL_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseDetailSheet(
    course: Course,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val tone = CoursePalette.forCourse(course, dark)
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
            // 顶部课程标题块
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(5.dp)
                        .height(42.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(tone.accent),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = course.displayTitle(),
                        style = MaterialTheme.typography.titleLarge,
                        color = cs.onSurface,
                    )
                    val place = listOf(course.campus, course.room)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    if (place.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = place,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tone.accent,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // 关键信息卡片
            val rows = buildList {
                if (course.day in 1..7 && course.periodStart > 0) {
                    val dayLabel = DAY_FULL_NAMES[course.day - 1]
                    val periodLabel = if (course.periodEnd > course.periodStart) {
                        "第 ${course.periodStart}-${course.periodEnd} 节"
                    } else {
                        "第 ${course.periodStart} 节"
                    }
                    val clock = "${ClassTime.start(course.periodStart)} – ${ClassTime.end(course.periodEnd)}"
                    add("上课时间" to "$dayLabel · $periodLabel（$clock）")
                }
                if (course.weekStart > 0) {
                    val weekRange = if (course.weekEnd > course.weekStart) {
                        "第 ${course.weekStart}-${course.weekEnd} 周"
                    } else {
                        "第 ${course.weekStart} 周"
                    }
                    val parity = if (course.parity.isNotBlank()) " · ${course.parity}" else ""
                    val total = course.totalWeeks?.let { "（共 ${it} 周）" } ?: ""
                    add("上课周次" to "$weekRange$parity$total")
                }
                if (course.teacher.isNotBlank()) add("授课教师" to course.teacher)
                if (course.classNo.isNotBlank()) add("教学班" to course.classNo)
                if (course.nature.isNotBlank()) add("课程性质" to course.nature)
                if (course.assessment.isNotBlank()) add("考核方式" to course.assessment)
                if (course.credits.isNotBlank()) add("学分" to course.credits)
                if (course.hourComposition.isNotBlank()) add("学时组成" to course.hourComposition)
                if (course.weeklyHours.isNotBlank() || course.totalHours.isNotBlank()) {
                    val hrs = listOfNotNull(
                        course.weeklyHours.takeIf { it.isNotBlank() }?.let { "周学时 $it" },
                        course.totalHours.takeIf { it.isNotBlank() }?.let { "总学时 $it" },
                    ).joinToString(" · ")
                    add("学时" to hrs)
                }
                course.enrollment?.let { add("选课人数" to "${it} 人") }
                if (course.composition.isNotBlank()) add("教学班组成" to course.composition)
                if (course.note.isNotBlank()) add("备注" to course.note)
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = cs.surface,
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    rows.forEachIndexed { idx, (k, v) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = k,
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.width(74.dp),
                            )
                            Text(
                                text = v,
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurface,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (idx < rows.lastIndex) {
                            HorizontalDivider(color = cs.outlineVariant, thickness = 0.6.dp)
                        }
                    }
                }
            }

            // 底部按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDelete,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("删除课程", color = cs.error, fontWeight = FontWeight.Medium)
                }
                FilledTonalButton(
                    onClick = onEdit,
                    modifier = Modifier.weight(1.4f).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("编辑课程", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** 同格存在多门课或课程与日程重叠时的选择面板 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlotConflictSheet(
    entries: List<GridEntry>,
    onSelectCourse: (Course) -> Unit,
    onSelectAgenda: (AgendaItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "该时段共有 ${entries.size} 项安排",
                style = MaterialTheme.typography.titleLarge,
                color = cs.onSurface,
            )
            Text(
                text = "点击任意一项查看详情或编辑",
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))

            entries.forEach { entry ->
                when (entry) {
                    is GridEntry.CourseEntry -> {
                        val c = entry.course
                        val tone = if (entry.activeThisWeek) {
                            CoursePalette.forCourse(c, dark)
                        } else {
                            CoursePalette.forDim(dark)
                        }
                        val sub = buildString {
                            append("第 ${c.periodStart}-${c.periodEnd} 节 · ${c.weekStart}-${c.weekEnd}周")
                            if (c.parity.isNotBlank()) append("(${c.parity})")
                            if (!entry.activeThisWeek) append(" · 非本周")
                            val loc = listOf(c.campus, c.room).filter { it.isNotBlank() }.joinToString(" ")
                            if (loc.isNotBlank()) append("\n@$loc")
                        }
                        ConflictRowCard(
                            title = c.displayTitle(),
                            subtitle = sub,
                            tag = if (entry.activeThisWeek) "课程" else "非本周",
                            accent = tone.accent,
                            onClick = { onSelectCourse(c) },
                        )
                    }

                    is GridEntry.AgendaEntry -> {
                        val a = entry.item
                        val tone = CoursePalette.forAgenda(dark)
                        val sub = "${a.timeLabel} · ${AgendaTime.durationLabel(a.durationMinutes)} · ${a.repeat.label}" +
                            if (a.note.isNotBlank()) "\n${a.note}" else ""
                        ConflictRowCard(
                            title = a.title,
                            subtitle = sub,
                            tag = "日程",
                            accent = tone.accent,
                            onClick = { onSelectAgenda(a) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConflictRowCard(
    title: String,
    subtitle: String,
    tag: String,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(cs.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accent),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = cs.onSurfaceVariant,
            )
        }
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = accent.copy(alpha = 0.14f),
        ) {
            Text(
                text = tag,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}
