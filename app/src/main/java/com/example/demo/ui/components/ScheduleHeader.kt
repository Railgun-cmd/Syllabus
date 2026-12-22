package com.example.demo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.demo.R
import com.example.demo.data.DateUtil

private val DAY_SHORT = listOf("一", "二", "三", "四", "五", "六", "日")
private val DAY_FULL = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

@Composable
fun ScheduleHeader(
    week: Int,
    currentWeek: Int?,
    todayDow: Int,
    today: Long,
    weekStart: Long,
    todayInSelectedWeek: Boolean,
    importing: Boolean,
    canPrev: Boolean,
    canNext: Boolean,
    agendaCount: Int,
    onPrevWeek: () -> Unit,
    onNextWeek: () -> Unit,
    onBackToCurrentWeek: () -> Unit,
    onAgenda: () -> Unit,
    onAdd: () -> Unit,
    onSettings: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cs.surface)
            .padding(top = 6.dp),
    ) {
        // 顶栏：左（周次 + 日期 + 回本周胶囊），右（操作图标组）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "第 $week 周",
                        style = MaterialTheme.typography.headlineSmall,
                        color = cs.onSurface,
                    )
                    if (currentWeek != null && week != currentWeek) {
                        Surface(
                            onClick = onBackToCurrentWeek,
                            shape = RoundedCornerShape(999.dp),
                            color = cs.primaryContainer,
                        ) {
                            Text(
                                text = "回本周",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            )
                        }
                    } else if (todayInSelectedWeek) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = cs.surfaceContainer,
                        ) {
                            Text(
                                text = DAY_FULL[(todayDow - 1).coerceIn(0, 6)],
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (todayInSelectedWeek) {
                        DateUtil.formatYmd(today)
                    } else {
                        "${DateUtil.formatMd(weekStart)} – ${DateUtil.formatMd(weekStart + 6)}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant,
                )
            }

            if (importing) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SmallStepButton(
                    symbol = "‹",
                    enabled = canPrev,
                    onClick = onPrevWeek,
                )
                SmallStepButton(
                    symbol = "›",
                    enabled = canNext,
                    onClick = onNextWeek,
                )
                Spacer(Modifier.width(2.dp))
                AgendaIconButton(
                    count = agendaCount,
                    onClick = onAgenda,
                )
                SoftIconButton(
                    symbol = "+",
                    onClick = onAdd,
                )
                SoftIconButton(
                    symbol = "⋯",
                    onClick = onSettings,
                )
            }
        }

        // 星期日期条
        WeekDateStrip(
            weekStart = weekStart,
            today = today,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(cs.outlineVariant),
        )
    }
}

@Composable
private fun SmallStepButton(
    symbol: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            color = if (enabled) cs.onSurfaceVariant else cs.outline,
        )
    }
}

@Composable
private fun SoftIconButton(
    symbol: String,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(cs.surfaceContainerLow)
            .border(0.8.dp, cs.outlineVariant, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            color = cs.onSurface,
        )
    }
}

@Composable
private fun AgendaIconButton(
    count: Int,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.size(36.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (count > 0) cs.secondaryContainer else cs.surfaceContainerLow)
                .border(
                    width = 0.8.dp,
                    color = if (count > 0) cs.secondary.copy(alpha = 0.35f) else cs.outlineVariant,
                    shape = RoundedCornerShape(10.dp),
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_calendar),
                contentDescription = "日程提醒",
                tint = if (count > 0) cs.secondary else cs.onSurface,
                modifier = Modifier.size(18.dp),
            )
        }
        if (count > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(cs.secondary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (count > 9) "9+" else "$count",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 10.sp,
                )
            }
        }
    }
}

@Composable
private fun WeekDateStrip(
    weekStart: Long,
    today: Long,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${DateUtil.monthOf(weekStart)}月",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(PERIOD_COL_WIDTH),
        )
        for (i in 0 until 7) {
            val day = weekStart + i
            val isToday = day == today
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = DAY_SHORT[i],
                    fontSize = 11.sp,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                    color = if (isToday) cs.primary else cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (isToday) cs.primary else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${DateUtil.dayOfMonthOf(day)}",
                        fontSize = 12.sp,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                        color = if (isToday) cs.onPrimary else cs.onSurface,
                    )
                }
            }
        }
    }
}
