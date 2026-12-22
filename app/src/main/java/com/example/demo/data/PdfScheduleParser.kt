package com.example.demo.data

import android.util.Log
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.InputStream

/**
 * 正方教务「班级课表」PDF 解析器。
 *
 * 与 Python 原型 parse_schedule.py 一一对应：
 *  1. 用 PDFStreamParser 拿到内容流的原始 COSString 字节（绕开 ToUnicode 缺失的问题）
 *  2. 按 UniGB-UCS2-H 编码把字节流解码成 UCS-2 文本
 *  3. 按 x 坐标分列（时间段/节次/周一~周日），按 y 间距把文字聚成课程块
 *  4. 跨页续接被截断的块，最后用正则抽取字段
 */
object PdfScheduleParser {

    private const val TAG = "PdfScheduleParser"

    /** 课表列边界（PDF user space x 坐标，来自表格矩形） */
    private val COL_BOUNDS = floatArrayOf(
        16f, 62.73f, 99.08f, 202.92f, 306.77f, 410.62f, 514.46f, 618.31f, 722.15f, 826f
    )

    /** 课程类型标记（导出 PDF 的图例: ★理论 ☆实验 □上机 ■实践） */
    private val MARKER_TYPE = mapOf("★" to "理论", "☆" to "实验", "□" to "上机", "■" to "实践")

    private data class RawRun(
        val text: String, val x: Float, val y: Float,
        val fontSize: Float, val renderMode: Int,
    )

    private class Block {
        val names = mutableListOf<String>()
        val details = mutableListOf<String>()
        var topY = 0f
        var lastY = 0f
    }

    /** 解析过程中暂存的课程（detail 可能跨页续接） */
    private class CourseDraft(
        val name: String,
        val day: Int,
        var detail: String,
        var clipped: Boolean,
    )

    data class ParsedResult(
        val meta: ScheduleMeta,
        val courses: List<Course>,
    )

    // ---------------- 入口 ----------------

    fun parse(input: InputStream): ParsedResult {
        val document = PDDocument.load(input)
        try {
            val pagesRuns = mutableListOf<List<RawRun>>()
            for (page in document.pages) {
                pagesRuns.add(extractRuns(page))
            }
            Log.i(TAG, "提取完成: ${pagesRuns.size} 页")
            return parsePages(pagesRuns)
        } finally {
            document.close()
        }
    }

    // ---------------- 第 1 步: 内容流 -> 带坐标的文字 ----------------

    private fun extractRuns(page: PDPage): List<RawRun> {
        val runs = mutableListOf<RawRun>()
        val parser = PDFStreamParser(page)
        // 注意: pdfbox-android 的 parse() 返回 void，token 要从 getTokens() 取
        parser.parse()
        val tokens = parser.getTokens()

        var tx = 0f
        var ty = 0f
        var fontSize = 0f
        var renderMode = 0

        for (i in tokens.indices) {
            val tok = tokens[i]
            if (tok !is Operator) continue
            when (tok.name) {
                "BT" -> { tx = 0f; ty = 0f }
                "Td", "TD" -> {
                    val nums = prevNumbers(tokens, i, 2)
                    if (nums.size == 2) { tx += nums[0]; ty += nums[1] }
                }
                "Tm" -> {
                    val nums = prevNumbers(tokens, i, 6)
                    if (nums.size == 6) { tx = nums[4]; ty = nums[5] }
                }
                "Tf" -> {
                    val prev = tokens.getOrNull(i - 1)
                    if (prev is COSNumber) fontSize = prev.floatValue()
                }
                "Tr" -> {
                    val prev = tokens.getOrNull(i - 1)
                    if (prev is COSNumber) renderMode = prev.intValue()
                }
                "Tj" -> {
                    val prev = tokens.getOrNull(i - 1)
                    if (prev is COSString) {
                        runs.add(RawRun(decodeUcs2(prev.bytes), tx, ty, fontSize, renderMode))
                    }
                }
                "TJ" -> {
                    val prev = tokens.getOrNull(i - 1)
                    if (prev is COSArray) {
                        val sb = StringBuilder()
                        for (el in prev) {
                            if (el is COSString) sb.append(decodeUcs2(el.bytes))
                        }
                        runs.add(RawRun(sb.toString(), tx, ty, fontSize, renderMode))
                    }
                }
            }
        }
        return runs
    }

    /** 读取运算符前 count 个数字操作数（与 Python 版一致） */
    private fun prevNumbers(tokens: List<Any>, opIndex: Int, count: Int): List<Float> {
        val out = mutableListOf<Float>()
        var j = opIndex - 1
        while (j >= 0 && out.size < count && tokens[j] is COSNumber) {
            out.add(0, (tokens[j] as COSNumber).floatValue())
            j--
        }
        return out
    }

    /**
     * 解码 UCS-2 BE 字节流。
     * PDFBox 解析 COSString 时已经展开了 \( \) \\ \n \t 等转义，
     * 这里直接按 2 字节大端读出 Unicode 码点（UniGB-UCS2-H 编码约定）。
     */
    private fun decodeUcs2(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size / 2)
        var i = 0
        while (i + 1 < bytes.size) {
            val code = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
            if (code != 0) sb.append(code.toChar())
            i += 2
        }
        return sb.toString()
    }

    // ---------------- 第 2 步: 聚类 + 字段抽取 ----------------

    private fun colOf(x: Float): Int? {
        for (ci in 0 until COL_BOUNDS.size - 1) {
            if (x >= COL_BOUNDS[ci] && x < COL_BOUNDS[ci + 1]) return ci
        }
        return null
    }

    private fun isNameFont(size: Float): Boolean = kotlin.math.abs(size - 9f) <= 0.6f
    private fun isDetailFont(size: Float): Boolean = kotlin.math.abs(size - 8f) <= 0.6f

    /** 一列文字按 y 聚类成块（课程名 ~9pt、详情 ~8pt；块间距 > 20 视为新块） */
    private fun clusterColumn(runs: List<RawRun>): List<Block> {
        val sorted = runs.sortedByDescending { it.y }
        val blocks = mutableListOf<Block>()
        var prevFs = -1f
        for (r in sorted) {
            if (r.text.isBlank()) continue
            var newBlock = false
            if (blocks.isEmpty()) {
                newBlock = true
            } else {
                val last = blocks.last()
                val gap = last.lastY - r.y
                if (isNameFont(r.fontSize) && isDetailFont(prevFs)) newBlock = true
                else if (gap > 20f) newBlock = true
            }
            if (newBlock) {
                blocks.add(Block().also { it.topY = r.y; it.lastY = r.y })
            }
            val b = blocks.last()
            if (isNameFont(r.fontSize)) b.names.add(r.text) else b.details.add(r.text)
            b.lastY = r.y
            prevFs = r.fontSize
        }
        return blocks
    }

    private fun match1(pattern: String, text: String): String? =
        Regex(pattern).find(text)?.groupValues?.getOrNull(1)?.trim()

    /**
     * 从详情文本中提取所有周次段，支持：
     * - 范围周：`1-16周`、`1-15周(单)`、`2-16周(双)`
     * - 单周：`5周`
     * - 多段周：`1-3周,5-8周`、`1-4周(单),6-8周`
     */
    internal fun parseWeekSegments(detail: String): List<Triple<Int, Int, String>> {
        val pattern = Regex("""(\d+)(?:-(\d+))?周(?:\((单|双)\))?""")
        val out = mutableListOf<Triple<Int, Int, String>>()
        for (m in pattern.findAll(detail)) {
            val s = m.groupValues[1].toIntOrNull() ?: continue
            val e = m.groupValues[2].toIntOrNull() ?: s
            val parity = when (m.groupValues[3]) {
                "单" -> "单周"
                "双" -> "双周"
                else -> ""
            }
            if (s > 0 && e >= s) {
                out.add(Triple(s, e, parity))
            }
        }
        return out
    }

    /** 把块的文字抽成 1..N 门 Course（多段周拆分为多条以便精准显示） */
    internal fun buildCoursesFromText(rawName: String, day: Int, detail: String): List<Course> {
        var name = rawName
        if (name.isBlank()) return emptyList()
        var type = ""
        for ((marker, t) in MARKER_TYPE) {
            if (name.contains(marker)) {
                type = t
                name = name.replace(marker, "")
            }
        }
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return emptyList()

        val pm = Regex("""[（(](\d+)(?:-(\d+))?节[)）]""").find(detail)
        val periodStart = pm?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val periodEnd = pm?.groupValues?.get(2)?.toIntOrNull() ?: periodStart
        // 过滤无节次的异常碎片，避免产生无法查看也无法删除的幽灵课程
        if (periodStart <= 0 || periodEnd < periodStart) return emptyList()

        val weekSegments = parseWeekSegments(detail).ifEmpty {
            listOf(Triple(1, 16, ""))
        }

        val classM = Regex("""教学班[:：](?:\((\d{4}-\d{4}-\d)\)-)?([^/]+)""").find(detail)
        val classNo = classM?.let { g ->
            val v = g.groupValues
            if (v[1].isNotEmpty()) "${v[1]}-${v[2]}" else v[2]
        }?.trim() ?: ""

        val campus = match1("""校区[:：]([^/]+)""", detail) ?: ""
        val room = match1("""场地[:：]([^/]+)""", detail) ?: ""
        val teacher = match1("""教师[:：]([^/]+)""", detail) ?: ""
        val composition = match1("""教学班组成[:：]([^/]+)""", detail) ?: ""
        val nature = match1("""课程性质[^:：]*[:：]([^/]+)""", detail) ?: ""
        val enrollment = match1("""选课人数[:：](\d+)""", detail)?.toIntOrNull()
        val assessment = match1("""考核方式[:：]([^/]+)""", detail) ?: ""
        val note = match1("""选课备注[:：]([^/]+)""", detail) ?: ""
        val hourComposition = match1("""课程学时组成[:：]([^/]+)""", detail) ?: ""
        val weeklyHours = match1("""周学时[:：]([\d.]+)""", detail) ?: ""
        val totalHours = match1("""总学时[:：]([\d.]+)""", detail) ?: ""
        val credits = match1("""学分[:：]([\d.]+)""", detail) ?: ""

        return weekSegments.map { (ws, we, parity) ->
            Course(
                name = cleanName,
                type = type,
                day = day,
                periodStart = periodStart,
                periodEnd = periodEnd,
                weekStart = ws,
                weekEnd = we,
                parity = parity,
                campus = campus,
                room = room,
                teacher = teacher,
                classNo = classNo,
                composition = composition,
                nature = nature,
                enrollment = enrollment,
                assessment = assessment,
                note = note,
                hourComposition = hourComposition,
                weeklyHours = weeklyHours,
                totalHours = totalHours,
                credits = credits,
            )
        }
    }

    private fun buildCourses(draft: CourseDraft): List<Course> =
        buildCoursesFromText(draft.name, draft.day, draft.detail)

    private fun parsePages(pagesRuns: List<List<RawRun>>): ParsedResult {
        val openBlocks = arrayOfNulls<CourseDraft>(9)  // 每列上一页被截断的块
        val drafts = mutableListOf<CourseDraft>()
        val others = mutableListOf<Course>()

        var semester = ""
        var className = ""
        var studentId = ""
        var major = ""
        var printTime = ""
        val othersRaw = mutableListOf<String>()

        for (pageRuns in pagesRuns) {
            val cols = Array(9) { mutableListOf<RawRun>() }

            for (r in pageRuns) {
                val ci = colOf(r.x) ?: continue
                cols[ci].add(r)

                // 表头与杂项信息
                val trimmed = r.text.trim()
                if (trimmed.contains("学年") && trimmed.contains("学期") && isDetailFont(r.fontSize)) {
                    semester = trimmed
                }
                if (trimmed.endsWith("课表") && r.fontSize >= 18f) {
                    className = trimmed.dropLast(2)
                }
                if (trimmed.startsWith("专业") && isDetailFont(r.fontSize)) {
                    major = trimmed.substringAfter("：", trimmed.substringAfter(":")).trim()
                }
                if (trimmed.startsWith("学号") && isDetailFont(r.fontSize)) {
                    studentId = trimmed.substringAfter("：", trimmed.substringAfter(":")).trim()
                }
                if (trimmed.contains("打印时间")) {
                    printTime = trimmed.substringAfter("：", trimmed.substringAfter(":")).trim()
                }
                if (trimmed.startsWith("其他课程")) {
                    othersRaw.add(trimmed)
                }
            }

            for (dayIdx in 2..8) {
                val dayRuns = cols[dayIdx].filter { isDetailFont(it.fontSize) || isNameFont(it.fontSize) }
                val blocks = clusterColumn(dayRuns)
                val day = dayIdx - 1

                for (b in blocks) {
                    if (b.names.isEmpty()) {
                        // 续接上一页被截断的块
                        val prev = openBlocks[dayIdx]
                        if (prev != null && prev.clipped) {
                            prev.detail += b.details.joinToString("")
                            prev.clipped = b.lastY < 60f
                        }
                        continue
                    }
                    val draft = CourseDraft(
                        name = b.names.joinToString(""),
                        day = day,
                        detail = b.details.joinToString(""),
                        clipped = b.lastY < 60f,
                    )
                    openBlocks[dayIdx] = draft
                    drafts.add(draft)
                }
                // 块完整结束时清除 open 状态，避免误续接
                openBlocks[dayIdx]?.let { if (!it.clipped) openBlocks[dayIdx] = null }
            }
        }

        // 其他课程（无固定节次，如军事技能）
        for (raw in othersRaw) {
            val body = raw.substringAfter("：", raw)
            for (seg in body.split(";")) {
                val s = seg.trim()
                if (s.isEmpty()) continue
                val m = Regex("""^(.+?)([★☆□■])(.+?)\(共(\d+)周\)/(\d+)-(\d+)周$""").find(s) ?: continue
                val g = m.groupValues
                others.add(
                    Course(
                        name = g[1],
                        type = MARKER_TYPE[g[2]] ?: "",
                        day = 0,
                        isOther = true,
                        teacher = g[3],
                        totalWeeks = g[4].toIntOrNull(),
                        weekStart = g[5].toIntOrNull() ?: 0,
                        weekEnd = g[6].toIntOrNull() ?: 0,
                    )
                )
            }
        }

        val courses = drafts.flatMap { buildCourses(it) } + others
        val meta = ScheduleMeta(
            semester = semester,
            className = className,
            studentId = studentId,
            major = major,
            printTime = printTime,
            termStartEpochDay = null, // 用户在 App 里设置
            importedAt = System.currentTimeMillis(),
        )
        Log.i(TAG, "解析完成: ${courses.size} 门课程")
        return ParsedResult(meta, courses)
    }
}
