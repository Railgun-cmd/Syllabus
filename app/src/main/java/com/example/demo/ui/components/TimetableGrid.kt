package com.example.demo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.demo.data.AgendaItem
import com.example.demo.data.AgendaTime
import com.example.demo.data.ClassTime
import com.example.demo.data.Course
import com.example.demo.ui.theme.CardTone
import com.example.demo.ui.theme.CoursePalette
import com.example.demo.ui.theme.EditorialColors

val CELL_HEIGHT: Dp = 66.dp
val PERIOD_COL_WIDTH: Dp = 44.dp

/** 网格内的一个可视化条目（课程或日程），用于统一冲突检测与点击回调 */
sealed interface GridEntry {
    val startPeriod: Int
    val endPeriod: Int
    val isActive: Boolean

    data class CourseEntry(
        val course: Course,
        override val startPeriod: Int,
        override val endPeriod: Int,
        val activeThisWeek: Boolean,
        val ended: Boolean,
        val todayEnded: Boolean,
    ) : GridEntry {
        override val isActive: Boolean get() = activeThisWeek
    }

    data class AgendaEntry(
        val item: AgendaItem,
        override val startPeriod: Int,
        override val endPeriod: Int,
        val past: Boolean,
    ) : GridEntry {
        override val isActive: Boolean get() = true
    }
}

private fun offsetOfPeriod(period: Int): Dp = CELL_HEIGHT * (period - 1)
private fun heightOfBlock(s: Int, e: Int): Dp = CELL_HEIGHT * (e - s + 1)
private fun gridHeight(): Dp = CELL_HEIGHT * ClassTime.PERIOD_COUNT

@Composable
fun TimetableGrid(
    courses: List<Course>,
    agenda: List<AgendaItem>,
    selectedWeek: Int,
    currentWeek: Int?,
    termStart: Long?,
    weekStart: Long,
    today: Long,
    todayDow: Int,
    todayInSelectedWeek: Boolean,
    nowMinutes: Int,
    onCourseClick: (Course) -> Unit,
    onAgendaClick: (AgendaItem) -> Unit,
    onConflictClick: (List<GridEntry>) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val scrollState = rememberScrollState()

    val validCourses = remember(courses) {
        courses.filter { !it.isOther && it.day in 1..7 && it.periodStart >= 1 }
    }
    val nowLinePos = remember(nowMinutes, todayInSelectedWeek) {
        if (todayInSelectedWeek) ClassTime.currentTimeGridPosition(nowMinutes) else null
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .verticalScroll(scrollState)
            .padding(bottom = 24.dp, end = 4.dp),
    ) {
        // 左侧节次时间栏
        Column(modifier = Modifier.width(PERIOD_COL_WIDTH)) {
            for (p in 1..ClassTime.PERIOD_COUNT) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(CELL_HEIGHT),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "$p",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = ClassTime.start(p),
                            fontSize = 9.sp,
                            color = cs.onSurfaceVariant,
                            lineHeight = 11.sp,
                        )
                        Text(
                            text = ClassTime.end(p),
                            fontSize = 9.sp,
                            color = cs.onSurfaceVariant.copy(alpha = 0.72f),
                            lineHeight = 11.sp,
                        )
                    }
                    // 午休（4-5节）和晚课（8-9节）之间加一点柔和分隔线提示
                    if (p == 4 || p == 8) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(0.55f)
                                .height(1.dp)
                                .background(cs.outline.copy(alpha = 0.7f)),
                        )
                    }
                }
            }
        }

        // 右侧 7 天课表区
        Box(
            modifier = Modifier
                .weight(1f)
                .height(gridHeight()),
        ) {
            // 极淡水平节次引导线（告别生硬网格）
            Column(modifier = Modifier.fillMaxSize()) {
                for (p in 1..ClassTime.PERIOD_COUNT) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(CELL_HEIGHT),
                    ) {
                        val isSectionBreak = (p == 4 || p == 8)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(if (isSectionBreak) 1.dp else 0.6.dp)
                                .background(
                                    if (isSectionBreak) {
                                        cs.outline.copy(alpha = 0.55f)
                                    } else {
                                        cs.outlineVariant.copy(alpha = 0.65f)
                                    }
                                ),
                        )
                    }
                }
            }

            // 7 天内容列
            Row(modifier = Modifier.fillMaxSize()) {
                for (day in 1..7) {
                    val dayEpoch = weekStart + (day - 1)
                    val isTodayCol = todayInSelectedWeek && day == todayDow

                    // 构建当天所有条目
                    val dayEntries = remember(
                        validCourses, agenda, day, dayEpoch, selectedWeek, currentWeek,
                        termStart, today, todayDow, todayInSelectedWeek, nowMinutes,
                    ) {
                        buildDayEntries(
                            courses = validCourses,
                            agenda = agenda,
                            day = day,
                            dayEpoch = dayEpoch,
                            selectedWeek = selectedWeek,
                            currentWeek = currentWeek,
                            termStart = termStart,
                            today = today,
                            todayDow = todayDow,
                            todayInSelectedWeek = todayInSelectedWeek,
                            nowMinutes = nowMinutes,
                        )
                    }

                    // 排序：底层非本周课程 -> 中层本周课程 -> 顶层日程（确保日程不再被非本周课遮挡）
                    val ordered = remember(dayEntries) {
                        dayEntries.sortedWith(
                            compareBy<GridEntry> { entry ->
                                when (entry) {
                                    is GridEntry.CourseEntry -> if (entry.activeThisWeek) 1 else 0
                                    is GridEntry.AgendaEntry -> 2
                                }
                            }.thenBy { it.startPeriod }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(
                                if (isTodayCol) cs.primary.copy(alpha = if (dark) 0.05f else 0.03f)
                                else Color.Transparent
                            ),
                    ) {
                        ordered.forEach { entry ->
                            // 找出与当前条目节次重叠的全部条目（用于显示 +N 角标与冲突列表）
                            val overlapping = ordered.filter { other ->
                                other.startPeriod <= entry.endPeriod && entry.startPeriod <= other.endPeriod
                            }
                            val extraCount = overlapping.size - 1
                            val onTap: () -> Unit = {
                                if (overlapping.size > 1) {
                                    onConflictClick(overlapping)
                                } else {
                                    when (entry) {
                                        is GridEntry.CourseEntry -> onCourseClick(entry.course)
                                        is GridEntry.AgendaEntry -> onAgendaClick(entry.item)
                                    }
                                }
                            }

                            when (entry) {
                                is GridEntry.CourseEntry -> {
                                    val tone = when {
                                        !entry.activeThisWeek || entry.ended -> CoursePalette.forDim(dark)
                                        else -> CoursePalette.forCourse(entry.course, dark)
                                    }
                                    CourseCard(
                                        entry = entry,
                                        tone = tone,
                                        extraCount = extraCount,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .offset(y = offsetOfPeriod(entry.startPeriod))
                                            .height(heightOfBlock(entry.startPeriod, entry.endPeriod)),
                                        onClick = onTap,
                                    )
                                }

                                is GridEntry.AgendaEntry -> {
                                    val tone = if (entry.past) CoursePalette.forDim(dark) else CoursePalette.forAgenda(dark)
                                    AgendaCard(
                                        entry = entry,
                                        tone = tone,
                                        extraCount = extraCount,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .offset(y = offsetOfPeriod(entry.startPeriod))
                                            .height(heightOfBlock(entry.startPeriod, entry.endPeriod)),
                                        onClick = onTap,
                                    )
                                }
                            }
                        }

                        // 实时当前时间红线（仅在今天这一列显示）
                        if (isTodayCol && nowLinePos != null) {
                            val yOffset = CELL_HEIGHT * nowLinePos
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .offset(y = (yOffset - 3.dp).coerceAtLeast(0.dp)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(EditorialColors.NowIndicator),
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .fillMaxWidth()
                                        .padding(start = 3.dp)
                                        .height(1.5.dp)
                                        .background(EditorialColors.NowIndicator),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun buildDayEntries(
    courses: List<Course>,
    agenda: List<AgendaItem>,
    day: Int,
    dayEpoch: Long,
    selectedWeek: Int,
    currentWeek: Int?,
    termStart: Long?,
    today: Long,
    todayDow: Int,
    todayInSelectedWeek: Boolean,
    nowMinutes: Int,
): List<GridEntry> {
    val result = mutableListOf<GridEntry>()

    courses.filter { it.day == day }.forEach { c ->
        val s = c.periodStart.coerceIn(1, ClassTime.PERIOD_COUNT)
        val e = c.periodEnd.coerceIn(s, ClassTime.PERIOD_COUNT)
        val activeThisWeek = c.activeInWeek(selectedWeek)
        val todayEnded = activeThisWeek && todayInSelectedWeek && c.day == todayDow &&
            nowMinutes > ClassTime.endMinutes(e)
        val pastEnded = activeThisWeek && (
            (currentWeek != null && selectedWeek < currentWeek) ||
                (todayInSelectedWeek && c.day < todayDow) ||
                todayEnded
            )
        result.add(
            GridEntry.CourseEntry(
                course = c,
                startPeriod = s,
                endPeriod = e,
                activeThisWeek = activeThisWeek,
                ended = pastEnded,
                todayEnded = todayEnded,
            )
        )
    }

    agenda.filter { AgendaTime.occursOn(it, dayEpoch, termStart) }.forEach { item ->
        val s = AgendaTime.startPeriod(item)
        val e = AgendaTime.endPeriod(item)
        val past = dayEpoch < today || (dayEpoch == today && nowMinutes > item.endMinuteOfDay)
        result.add(
            GridEntry.AgendaEntry(
                item = item,
                startPeriod = s,
                endPeriod = e,
                past = past,
            )
        )
    }

    return result
}

@Composable
private fun CourseCard(
    entry: GridEntry.CourseEntry,
    tone: CardTone,
    extraCount: Int,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val c = entry.course
    val span = entry.endPeriod - entry.startPeriod + 1
    val shape = RoundedCornerShape(6.dp)

    Box(
        modifier = modifier
            .padding(horizontal = 1.5.dp, vertical = 1.5.dp)
            .clip(shape)
            .background(tone.bg)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.5.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = c.name,
                fontSize = 11.5.sp,
                lineHeight = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = tone.title,
                maxLines = if (span <= 1) 2 else 3,
                overflow = TextOverflow.Ellipsis,
            )

            val place = listOf(c.room.ifBlank { c.campus }).firstOrNull { it.isNotBlank() }.orEmpty()
            if (place.isNotBlank() && span >= 2) {
                Text(
                    text = "@$place",
                    fontSize = 9.5.sp,
                    lineHeight = 11.5.sp,
                    color = tone.sub,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val badge = when {
                !entry.activeThisWeek -> "非本周"
                entry.todayEnded -> "已上"
                c.type.isNotBlank() && span >= 2 -> c.type
                else -> ""
            }
            if (badge.isNotBlank()) {
                Spacer(Modifier.weight(1f, fill = false))
                Text(
                    text = badge,
                    fontSize = 8.5.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = tone.sub,
                    maxLines = 1,
                )
            }
        }

        if (extraCount > 0) {
            OverlapBadge(
                extraCount = extraCount,
                bg = Color.Black.copy(alpha = 0.28f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp),
            )
        }
    }
}

@Composable
private fun AgendaCard(
    entry: GridEntry.AgendaEntry,
    tone: CardTone,
    extraCount: Int,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val item = entry.item
    val span = entry.endPeriod - entry.startPeriod + 1
    val shape = RoundedCornerShape(6.dp)

    Box(
        modifier = modifier
            .padding(horizontal = 1.5.dp, vertical = 1.5.dp)
            .clip(shape)
            .background(tone.bg)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.5.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.22f))
                    .padding(horizontal = 3.dp, vertical = 0.5.dp),
            ) {
                Text(
                    text = item.timeLabel,
                    fontSize = 8.5.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = tone.title,
                    maxLines = 1,
                )
            }
            Text(
                text = item.title,
                fontSize = 11.5.sp,
                lineHeight = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = tone.title,
                maxLines = if (span <= 1) 2 else 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.past) {
                Text(
                    text = "已过",
                    fontSize = 8.5.sp,
                    lineHeight = 10.sp,
                    color = tone.sub,
                    maxLines = 1,
                )
            }
        }

        if (extraCount > 0) {
            OverlapBadge(
                extraCount = extraCount,
                bg = Color.Black.copy(alpha = 0.28f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp),
            )
        }
    }
}

@Composable
private fun OverlapBadge(
    extraCount: Int,
    bg: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(3.dp))
            .background(bg)
            .padding(horizontal = 3.5.dp, vertical = 0.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "+$extraCount",
            fontSize = 8.sp,
            lineHeight = 9.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}
