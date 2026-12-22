package com.example.demo.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.demo.data.ClassTime
import com.example.demo.data.Course

private val EDIT_DAYS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private val PARITIES = listOf("" to "每周", "单周" to "单周", "双周" to "双周")

/** 添加 / 编辑课程 BottomSheet（使用 FlowRow 避免窄屏裁剪，编辑时完整保留隐藏字段） */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CourseEditSheet(
    initial: Course?,
    defaultDay: Int,
    onSave: (Course) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
    var day by remember(initial) { mutableIntStateOf(initial?.day?.takeIf { it in 1..7 } ?: defaultDay) }
    var periodStart by remember(initial) { mutableIntStateOf(initial?.periodStart?.takeIf { it in 1..ClassTime.PERIOD_COUNT } ?: 1) }
    var periodEnd by remember(initial) { mutableIntStateOf(initial?.periodEnd?.takeIf { it in 1..ClassTime.PERIOD_COUNT } ?: 2) }
    var weekStartText by remember(initial) { mutableStateOf((initial?.weekStart?.takeIf { it > 0 } ?: 1).toString()) }
    var weekEndText by remember(initial) { mutableStateOf((initial?.weekEnd?.takeIf { it > 0 } ?: 16).toString()) }
    var parity by remember(initial) { mutableStateOf(initial?.parity ?: "") }
    var campus by remember(initial) { mutableStateOf(initial?.campus ?: "") }
    var room by remember(initial) { mutableStateOf(initial?.room ?: "") }
    var teacher by remember(initial) { mutableStateOf(initial?.teacher ?: "") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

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
                text = if (initial == null) "添加课程" else "编辑课程",
                style = MaterialTheme.typography.titleLarge,
                color = cs.onSurface,
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it; errorMsg = null },
                label = { Text("课程名称 *") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            // 星期选择（FlowRow 防止窄屏裁切）
            FieldSectionLabel("上课星期")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                EDIT_DAYS.forEachIndexed { idx, label ->
                    val d = idx + 1
                    FilterChip(
                        selected = day == d,
                        onClick = { day = d },
                        label = { Text(label, fontSize = 12.sp) },
                    )
                }
            }

            // 节次选择
            FieldSectionLabel("节次（第 $periodStart – $periodEnd 节 · ${ClassTime.start(periodStart)}–${ClassTime.end(periodEnd)}）")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StepperField(
                    label = "开始节",
                    value = periodStart,
                    min = 1,
                    max = ClassTime.PERIOD_COUNT,
                    onChange = {
                        periodStart = it
                        if (periodEnd < it) periodEnd = it
                    },
                    modifier = Modifier.weight(1f),
                )
                StepperField(
                    label = "结束节",
                    value = periodEnd,
                    min = periodStart,
                    max = ClassTime.PERIOD_COUNT,
                    onChange = { periodEnd = it },
                    modifier = Modifier.weight(1f),
                )
            }

            // 周次与单双周
            FieldSectionLabel("周次范围与单双周")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = weekStartText,
                    onValueChange = { weekStartText = it.filter(Char::isDigit).take(2); errorMsg = null },
                    label = { Text("起始周") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = weekEndText,
                    onValueChange = { weekEndText = it.filter(Char::isDigit).take(2); errorMsg = null },
                    label = { Text("结束周") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PARITIES.forEach { (value, label) ->
                    FilterChip(
                        selected = parity == value,
                        onClick = { parity = value },
                        label = { Text(label, fontSize = 12.sp) },
                    )
                }
            }

            // 地点与教师
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = campus,
                    onValueChange = { campus = it },
                    label = { Text("校区") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = room,
                    onValueChange = { room = it },
                    label = { Text("教室") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1.3f),
                )
            }

            OutlinedTextField(
                value = teacher,
                onValueChange = { teacher = it },
                label = { Text("授课教师") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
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
                        val trimmedName = name.trim()
                        if (trimmedName.isEmpty()) {
                            errorMsg = "请输入课程名称"
                            return@Button
                        }
                        val ws = weekStartText.toIntOrNull()?.coerceIn(1, 30) ?: 1
                        val we = weekEndText.toIntOrNull()?.coerceIn(ws, 30) ?: ws
                        // 编辑时用 copy() 保留 classNo / isOther / totalWeeks / credits 等全部导入字段
                        val saved = (initial ?: Course(name = trimmedName)).copy(
                            name = trimmedName,
                            day = day,
                            periodStart = periodStart,
                            periodEnd = periodEnd.coerceAtLeast(periodStart),
                            weekStart = ws,
                            weekEnd = we,
                            parity = parity,
                            campus = campus.trim(),
                            room = room.trim(),
                            teacher = teacher.trim(),
                            isOther = false,
                        )
                        onSave(saved)
                    },
                    modifier = Modifier.weight(1.4f).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("保存课程", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun FieldSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun StepperField(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        OutlinedButton(
            onClick = { if (value > min) onChange(value - 1) },
            enabled = value > min,
            shape = RoundedCornerShape(10.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            modifier = Modifier.height(40.dp).weight(0.7f),
        ) {
            Text("−", fontSize = 18.sp)
        }
        Column(
            modifier = Modifier.weight(1.2f),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        ) {
            Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("第 $value 节", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        OutlinedButton(
            onClick = { if (value < max) onChange(value + 1) },
            enabled = value < max,
            shape = RoundedCornerShape(10.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            modifier = Modifier.height(40.dp).weight(0.7f),
        ) {
            Text("+", fontSize = 18.sp)
        }
    }
}
