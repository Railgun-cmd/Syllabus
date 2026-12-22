package com.example.demo.ui.theme

import androidx.compose.ui.graphics.Color
import com.example.demo.data.Course

/**
 * 高对比清晰色板（沿用原版狮课表实色高可读思路，适度调优明度与饱和度）：
 * - App 课程块：实色背景 + 清晰白字，弱光/强光下均一眼看清；
 * - 桌面小组件：复用同一组 accentArgb 作为左侧高对比竖条与时间标色。
 */
data class CardTone(
    val bgArgb: Int,
    val accentArgb: Int,
    val titleArgb: Int,
    val subArgb: Int,
) {
    val bg: Color get() = Color(bgArgb)
    val accent: Color get() = Color(accentArgb)
    val title: Color get() = Color(titleArgb)
    val sub: Color get() = Color(subArgb)
}

object CoursePalette {

    private val WHITE = 0xFFFFFFFF.toInt()
    private val WHITE_SUB = 0xE6FFFFFF.toInt()

    // 10 组浅色模式高对比实色课程块（清晰不刺眼）
    private val LIGHT_COURSES = listOf(
        CardTone(0xFF3E6FD0.toInt(), 0xFF3E6FD0.toInt(), WHITE, WHITE_SUB), // 群青蓝
        CardTone(0xFF2B9A78.toInt(), 0xFF2B9A78.toInt(), WHITE, WHITE_SUB), // 青瓷绿
        CardTone(0xFFD97B34.toInt(), 0xFFD97B34.toInt(), WHITE, WHITE_SUB), // 暖橘橙
        CardTone(0xFF7461C2.toInt(), 0xFF7461C2.toInt(), WHITE, WHITE_SUB), // 靛紫
        CardTone(0xFFC44D6B.toInt(), 0xFFC44D6B.toInt(), WHITE, WHITE_SUB), // 玫瑰红
        CardTone(0xFF2E8EAF.toInt(), 0xFF2E8EAF.toInt(), WHITE, WHITE_SUB), // 湖水青
        CardTone(0xFFB58628.toInt(), 0xFFB58628.toInt(), WHITE, WHITE_SUB), // 琥珀金
        CardTone(0xFF4B8A5C.toInt(), 0xFF4B8A5C.toInt(), WHITE, WHITE_SUB), // 森林绿
        CardTone(0xFF9157A8.toInt(), 0xFF9157A8.toInt(), WHITE, WHITE_SUB), // 梅子紫
        CardTone(0xFF487E96.toInt(), 0xFF487E96.toInt(), WHITE, WHITE_SUB), // 石板蓝
    )

    // 10 组深色模式稳重高对比实色课程块
    private val DARK_COURSES = listOf(
        CardTone(0xFF2E549E.toInt(), 0xFF6B9BFF.toInt(), WHITE, WHITE_SUB),
        CardTone(0xFF1F755B.toInt(), 0xFF4AD0A4.toInt(), WHITE, WHITE_SUB),
        CardTone(0xFFA85C24.toInt(), 0xFFF2995B.toInt(), WHITE, WHITE_SUB),
        CardTone(0xFF574796.toInt(), 0xFFA28DF0.toInt(), WHITE, WHITE_SUB),
        CardTone(0xFF963850.toInt(), 0xFFF07898.toInt(), WHITE, WHITE_SUB),
        CardTone(0xFF216D87.toInt(), 0xFF56BCE0.toInt(), WHITE, WHITE_SUB),
        CardTone(0xFF8C661C.toInt(), 0xFFE3B44B.toInt(), WHITE, WHITE_SUB),
        CardTone(0xFF386B46.toInt(), 0xFF7DC278.toInt(), WHITE, WHITE_SUB),
        CardTone(0xFF6F3F82.toInt(), 0xFFCA83D6.toInt(), WHITE, WHITE_SUB),
        CardTone(0xFF356073.toInt(), 0xFF72AEC2.toInt(), WHITE, WHITE_SUB),
    )

    val AGENDA_LIGHT = CardTone(
        bgArgb = 0xFFD97706.toInt(),
        accentArgb = 0xFFD97706.toInt(),
        titleArgb = WHITE,
        subArgb = WHITE_SUB,
    )

    val AGENDA_DARK = CardTone(
        bgArgb = 0xFFB45E04.toInt(),
        accentArgb = 0xFFF59E0B.toInt(),
        titleArgb = WHITE,
        subArgb = WHITE_SUB,
    )

    val DIM_LIGHT = CardTone(
        bgArgb = 0xFFC5C7CE.toInt(),
        accentArgb = 0xFF8A8E99.toInt(),
        titleArgb = 0xFFFFFFFF.toInt(),
        subArgb = 0xEBFFFFFF.toInt(),
    )

    val DIM_DARK = CardTone(
        bgArgb = 0xFF323642.toInt(),
        accentArgb = 0xFF6B7182.toInt(),
        titleArgb = 0xFFB5BAC7.toInt(),
        subArgb = 0xFF8C92A3.toInt(),
    )

    fun forCourse(course: Course, darkTheme: Boolean): CardTone {
        val list = if (darkTheme) DARK_COURSES else LIGHT_COURSES
        return list[course.colorHash() % list.size]
    }

    fun forAgenda(darkTheme: Boolean): CardTone = if (darkTheme) AGENDA_DARK else AGENDA_LIGHT

    fun forDim(darkTheme: Boolean): CardTone = if (darkTheme) DIM_DARK else DIM_LIGHT
}
