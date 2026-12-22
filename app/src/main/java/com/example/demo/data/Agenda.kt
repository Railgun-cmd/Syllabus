package com.example.demo.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.Locale

/** 日程重复方式 */
enum class AgendaRepeat(val label: String) {
    ONCE("仅一次"),
    WEEKLY("每周"),
    ODD("单周"),
    EVEN("双周");

    val isRepeating: Boolean get() = this != ONCE
}

/**
 * 自定义日程。
 *
 * 时间用「本地日期 epochDay + 当天第几分钟」表示，而不是毫秒时间戳，
 * 这样跨时区、跨夏令时都不会把 08:30 变成 07:30。
 *
 * @param startEpochDay 首次提醒的本地日期。重复日程以此日期的星期为锚点；
 *                      保存时会被规整为「下一次真正会提醒的日期」。
 * @param minuteOfDay   0..1439，自由到分钟，不要求落在某一节课上。
 * @param durationMinutes 课表里日程块的显示时长，也用于判断是否已过。
 * @param repeat        仅一次 / 每周 / 单周 / 双周。
 * @param ringtone      铃声 URI；空串表示系统默认闹钟铃声。
 */
data class AgendaItem(
    val id: Long = 0L,
    val title: String,
    val note: String = "",
    val startEpochDay: Long,
    val minuteOfDay: Int = 8 * 60,
    val durationMinutes: Int = 60,
    val repeat: AgendaRepeat = AgendaRepeat.ONCE,
    val enabled: Boolean = true,
    val ringtone: String = "",
) {
    /** 1=周一 ... 7=周日 */
    val dayOfWeek: Int get() = DateUtil.dowOf(startEpochDay)

    val hour: Int get() = minuteOfDay / 60
    val minute: Int get() = minuteOfDay % 60

    /** 结束分钟（当天 24:00 封顶，避免跨天） */
    val endMinuteOfDay: Int get() = (minuteOfDay + durationMinutes).coerceAtMost(24 * 60)

    val timeLabel: String
        get() = String.format(Locale.CHINA, "%02d:%02d", hour, minute)
}

/** 保证每条日程都有唯一 id（旧版本全用当前时间戳，偶发碰撞） */
fun List<AgendaItem>.withUniqueAgendaIds(): List<AgendaItem> {
    val used = HashSet<Long>()
    var next = 1L
    return map { item ->
        if (item.id > 0L && used.add(item.id)) {
            item
        } else {
            while (used.contains(next)) next++
            used.add(next)
            item.copy(id = next++)
        }
    }
}

/**
 * 日程本地存储：files/agenda.json。
 *
 * 与课表完全分开，所以「清空全部课程」不会误删日程；
 * 没有导入课表（没有开学日期）也能独立使用。
 */
class AgendaStore(private val file: File) {

    constructor(context: Context) : this(File(context.filesDir, "agenda.json"))

    @Synchronized
    fun load(): List<AgendaItem> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length())
                .mapNotNull { i -> arr.optJSONObject(i)?.let(::parseItem) }
                .withUniqueAgendaIds()
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun save(items: List<AgendaItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("note", item.note)
                put("startEpochDay", item.startEpochDay)
                put("minuteOfDay", item.minuteOfDay)
                put("durationMinutes", item.durationMinutes)
                put("repeat", item.repeat.name)
                put("enabled", item.enabled)
                put("ringtone", item.ringtone)
            })
        }
        writeAtomically(file, arr.toString())
    }

    /** 兼容 build 34 留下的旧格式（triggerAt + parity） */
    private fun parseItem(o: JSONObject): AgendaItem? {
        val title = o.optString("title").trim()
        if (title.isEmpty()) return null

        val hasNewDate = o.has("startEpochDay") && !o.isNull("startEpochDay")
        val legacyTrigger = o.optLong("triggerAt", 0L)

        val startEpochDay: Long
        val minuteOfDay: Int
        if (hasNewDate) {
            startEpochDay = o.optLong("startEpochDay")
            minuteOfDay = o.optInt("minuteOfDay", 8 * 60)
        } else if (legacyTrigger > 0L) {
            startEpochDay = DateUtil.epochDayOf(legacyTrigger)
            val cal = Calendar.getInstance().apply { timeInMillis = legacyTrigger }
            minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        } else {
            return null
        }
        if (startEpochDay <= 0L) return null

        val repeat = if (hasNewDate) {
            runCatching { AgendaRepeat.valueOf(o.optString("repeat", "ONCE")) }
                .getOrDefault(AgendaRepeat.ONCE)
        } else {
            when (o.optString("parity")) {
                "单周" -> AgendaRepeat.ODD
                "双周" -> AgendaRepeat.EVEN
                else -> AgendaRepeat.ONCE
            }
        }

        return AgendaItem(
            id = o.optLong("id"),
            title = title,
            note = o.optString("note"),
            startEpochDay = startEpochDay,
            minuteOfDay = minuteOfDay.coerceIn(0, AgendaTime.MINUTES_PER_DAY - 1),
            durationMinutes = o.optInt("durationMinutes", 60).coerceIn(5, 720),
            repeat = repeat,
            enabled = o.optBoolean("enabled", true),
            ringtone = o.optString("ringtone"),
        )
    }
}

/** 日程的日期 / 周次 / 课表位置计算 */
object AgendaTime {

    const val MINUTES_PER_DAY = 24 * 60

    /** 某个 epochDay 的 HH:mm -> 本地毫秒时间戳 */
    fun millisAt(epochDay: Long, minuteOfDay: Int): Long {
        val cal = DateUtil.calOf(epochDay)
        val m = minuteOfDay.coerceIn(0, MINUTES_PER_DAY - 1)
        cal.set(Calendar.HOUR_OF_DAY, m / 60)
        cal.set(Calendar.MINUTE, m % 60)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /**
     * 这条日程在某个具体日期是否会发生。
     *
     * 单双周优先按「学期第几周」判断（与课程的单双周一致）；
     * 没设置开学日期时，以起始日期所在周为单周、之后每两周重复。
     */
    fun occursOn(item: AgendaItem, epochDay: Long, termStart: Long?): Boolean {
        if (!item.enabled) return false
        val diff = epochDay - item.startEpochDay
        if (diff < 0L || diff % 7L != 0L) return false
        if (DateUtil.dowOf(epochDay) != item.dayOfWeek) return false

        return when (item.repeat) {
            AgendaRepeat.ONCE -> diff == 0L
            AgendaRepeat.WEEKLY -> true
            AgendaRepeat.ODD, AgendaRepeat.EVEN -> {
                val wantOdd = item.repeat == AgendaRepeat.ODD
                val week = DateUtil.weekOf(epochDay, termStart)
                if (week != null) {
                    week >= 1 && (week % 2 == 1) == wantOdd
                } else {
                    ((diff / 7L) % 2L) == 0L
                }
            }
        }
    }

    /** 下一次会响铃的时间戳（严格晚于 afterMillis）；没有则 null */
    fun nextOccurrenceMillis(
        item: AgendaItem,
        termStart: Long?,
        afterMillis: Long = System.currentTimeMillis(),
    ): Long? {
        if (!item.enabled) return null
        val afterDay = DateUtil.epochDayOf(afterMillis)
        var day = maxOf(item.startEpochDay, afterDay)
        val limit = day + 800L
        while (day <= limit) {
            if (occursOn(item, day, termStart)) {
                val trigger = millisAt(day, item.minuteOfDay)
                if (trigger > afterMillis) return trigger
            }
            day++
        }
        return null
    }

    /** 供界面使用：下一次提醒日期（本地 epochDay） */
    fun nextOccurrenceDay(
        item: AgendaItem,
        termStart: Long?,
        afterMillis: Long = System.currentTimeMillis(),
    ): Long? = nextOccurrenceMillis(item, termStart, afterMillis)?.let(DateUtil::epochDayOf)

    /**
     * 保存前规整：
     * 1. 单双周自动对齐到学期周次；
     * 2. 把「首次日期」推进到下一次真正会提醒的日期；
     * 3. 仅一次且时间已过 -> 返回 null（界面提示）。
     */
    fun normalizeForSave(item: AgendaItem, termStart: Long?, nowMillis: Long): AgendaItem? {
        var candidate = item.copy(
            title = item.title.trim(),
            note = item.note.trim(),
            enabled = true,
        )
        if (candidate.title.isEmpty()) return null

        if (candidate.repeat == AgendaRepeat.ONCE) {
            val trigger = millisAt(candidate.startEpochDay, candidate.minuteOfDay)
            return if (trigger > nowMillis) candidate else null
        }

        if (candidate.repeat == AgendaRepeat.ODD || candidate.repeat == AgendaRepeat.EVEN) {
            val wantOdd = candidate.repeat == AgendaRepeat.ODD
            if (termStart != null) {
                val week = DateUtil.weekOf(candidate.startEpochDay, termStart)
                if (week != null && week >= 1 && (week % 2 == 1) != wantOdd) {
                    candidate = candidate.copy(startEpochDay = candidate.startEpochDay + 7)
                }
            } else {
                // 没有开学日期时，用「当前显示周」作为单双周的锚点：
                // 现在显示第 1 周，选「双周」就先挪到下一周再找首次提醒。
                val displayWeek = (
                    (candidate.startEpochDay - DateUtil.mondayOf(DateUtil.today())) / 7L + 1L
                    ).toInt()
                val isOdd = Math.floorMod(displayWeek, 2) == 1
                if (isOdd != wantOdd) {
                    candidate = candidate.copy(startEpochDay = candidate.startEpochDay + 7)
                }
            }
        }

        val next = nextOccurrenceMillis(candidate, termStart, nowMillis) ?: return null
        return candidate.copy(startEpochDay = DateUtil.epochDayOf(next))
    }

    /** 日程块在课表里的起始节次 */
    fun startPeriod(item: AgendaItem): Int = periodOf(item.minuteOfDay)

    /** 日程块在课表里的结束节次（按时长映射） */
    fun endPeriod(item: AgendaItem): Int {
        val endMinute = (item.minuteOfDay + item.durationMinutes)
            .coerceAtMost(MINUTES_PER_DAY) - 1
        val start = startPeriod(item)
        var last = start
        // 只延伸到「开始时间不晚于日程结束」的节次，
        // 避免 17:00-18:00 这种跨晚饭时间的日程一直画到第 9 节。
        for (p in start..ClassTime.PERIOD_COUNT) {
            val periodStart = ClassTime.toMinutes(ClassTime.start(p))
            if (periodStart <= endMinute) last = p else break
        }
        return last
    }

    /** 任意分钟 -> 最近/所在节次；课间与课前课后都能落在合理位置 */
    fun periodOf(minuteOfDay: Int): Int {
        val minute = minuteOfDay.coerceIn(0, MINUTES_PER_DAY - 1)
        for (p in 1..ClassTime.PERIOD_COUNT) {
            val start = ClassTime.toMinutes(ClassTime.start(p))
            val end = ClassTime.toMinutes(ClassTime.end(p))
            if (minute in start..end) return p
        }
        for (p in 1..ClassTime.PERIOD_COUNT) {
            if (minute < ClassTime.toMinutes(ClassTime.start(p))) return p
        }
        return ClassTime.PERIOD_COUNT
    }

    /** "第9周（单周）"；未设置开学日期时返回 null */
    fun weekHint(epochDay: Long, termStart: Long?): String? {
        val week = DateUtil.weekOf(epochDay, termStart) ?: return null
        if (week < 1) return null
        return "第${week}周（${if (week % 2 == 1) "单周" else "双周"}）"
    }

    fun durationLabel(minutes: Int): String = when {
        minutes < 60 -> "${minutes}分钟"
        minutes % 60 == 0 -> "${minutes / 60}小时"
        else -> "${minutes / 60}小时${minutes % 60}分"
    }
}
