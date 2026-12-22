package com.example.demo.widget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.core.content.ContextCompat
import com.example.demo.R
import com.example.demo.data.AgendaItem
import com.example.demo.data.AgendaStore
import com.example.demo.data.AgendaTime
import com.example.demo.data.ClassTime
import com.example.demo.data.Course
import com.example.demo.data.DateUtil
import com.example.demo.data.ScheduleStore
import com.example.demo.ui.theme.CoursePalette
import java.util.Locale

/**
 * 原生可滚动桌面小组件的列表数据服务：
 * - 系统原生文字渲染，清晰锐利；
 * - 「今天」栏自动将正在上/未上的课程与日程置顶，已上完的沉到底部并灰显；
 * - 「明天」栏按上课时间顺序展示全部安排。
 */
class ScheduleWidgetService : RemoteViewsService() {

    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val dayOffset = intent.getIntExtra(EXTRA_DAY_OFFSET, 0)
        return ScheduleListFactory(applicationContext, dayOffset)
    }

    companion object {
        const val EXTRA_DAY_OFFSET = "day_offset"

        internal data class RowModel(
            val id: Long,
            val title: String,
            val location: String,
            val timeText: String,
            val sortMinute: Int,
            val barColor: Int,
            val ended: Boolean,
        )

        internal fun loadEntriesForDay(context: Context, dayOffset: Int): List<RowModel> {
            val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val snap = runCatching { ScheduleStore(context).load() }.getOrNull()
            val courses: List<Course> = snap?.courses ?: emptyList()
            val termStart = snap?.meta?.termStartEpochDay
            val agendas: List<AgendaItem> = runCatching { AgendaStore(context).load() }.getOrDefault(emptyList())

            val targetDay = DateUtil.today() + dayOffset
            val dow = DateUtil.dowOf(targetDay)
            val wk = DateUtil.weekOf(targetDay, termStart)
            val isToday = dayOffset == 0
            val nowMinutes = DateUtil.nowMinutesOfDay()
            val dimBar = if (dark) 0xFF4D5466.toInt() else 0xFFC0C5D0.toInt()

            val courseRows = courses.filter { c ->
                !c.isOther && c.day == dow && c.periodStart >= 1 &&
                    (wk == null || c.activeInWeek(wk))
            }.map { c ->
                val endP = c.periodEnd.coerceAtLeast(c.periodStart)
                val startStr = ClassTime.start(c.periodStart)
                val endStr = ClassTime.end(endP)
                val ended = isToday && nowMinutes > ClassTime.endMinutes(endP)
                val inProgress = isToday && nowMinutes in ClassTime.startMinutes(c.periodStart)..ClassTime.endMinutes(endP)
                val loc = listOf(c.campus, c.room).filter { it.isNotBlank() }.joinToString(" ")
                val suffix = when {
                    inProgress -> " · 上课中"
                    ended -> " · 已上"
                    else -> ""
                }
                RowModel(
                    id = c.id,
                    title = c.name,
                    location = loc,
                    timeText = "$startStr - $endStr$suffix",
                    sortMinute = ClassTime.startMinutes(c.periodStart),
                    barColor = if (ended) dimBar else CoursePalette.forCourse(c, dark).accentArgb,
                    ended = ended,
                )
            }

            val agendaRows = agendas.filter { a ->
                AgendaTime.occursOn(a, targetDay, termStart)
            }.map { a ->
                val endM = a.endMinuteOfDay
                val endLabel = String.format(Locale.CHINA, "%02d:%02d", (endM / 60).coerceAtMost(23), endM % 60)
                val ended = isToday && nowMinutes > a.endMinuteOfDay
                val inProgress = isToday && nowMinutes in a.minuteOfDay..a.endMinuteOfDay
                val suffix = when {
                    inProgress -> " · 进行中"
                    ended -> " · 已过"
                    else -> ""
                }
                RowModel(
                    id = 1_000_000L + a.id,
                    title = "日程·${a.title}",
                    location = a.note,
                    timeText = "${a.timeLabel} - $endLabel$suffix",
                    sortMinute = a.minuteOfDay,
                    barColor = if (ended) dimBar else CoursePalette.forAgenda(dark).accentArgb,
                    ended = ended,
                )
            }

            // 今天：未上/正在上的课自动置顶，已上完的沉到底部（各自仍按时间正序）
            return (courseRows + agendaRows).sortedWith(
                compareBy<RowModel> { it.ended }.thenBy { it.sortMinute }
            )
        }
    }

    private class ScheduleListFactory(
        private val context: Context,
        private val dayOffset: Int,
    ) : RemoteViewsFactory {

        private var items: List<RowModel> = emptyList()

        override fun onCreate() = Unit

        override fun onDataSetChanged() {
            items = loadEntriesForDay(context, dayOffset)
        }

        override fun onDestroy() {
            items = emptyList()
        }

        override fun getCount(): Int = items.size

        override fun getViewAt(position: Int): RemoteViews {
            val rv = RemoteViews(context.packageName, R.layout.widget_course_item)
            val row = items.getOrNull(position) ?: return rv

            val normalText = ContextCompat.getColor(context, R.color.widget_text)
            val subText = ContextCompat.getColor(context, R.color.widget_sub)
            val dimText = ContextCompat.getColor(context, R.color.widget_dim_text)

            rv.setInt(R.id.itemBar, "setColorFilter", row.barColor)
            rv.setTextViewText(R.id.itemTitle, row.title)
            rv.setTextColor(R.id.itemTitle, if (row.ended) dimText else normalText)

            if (row.location.isNotBlank()) {
                rv.setViewVisibility(R.id.itemLocation, View.VISIBLE)
                rv.setTextViewText(R.id.itemLocation, row.location)
                rv.setTextColor(R.id.itemLocation, if (row.ended) dimText else subText)
            } else {
                rv.setViewVisibility(R.id.itemLocation, View.GONE)
            }

            rv.setTextViewText(R.id.itemTime, row.timeText)
            rv.setTextColor(R.id.itemTime, if (row.ended) dimText else subText)

            rv.setOnClickFillInIntent(R.id.itemRoot, Intent())
            return rv
        }

        override fun getLoadingView(): RemoteViews? = null

        override fun getViewTypeCount(): Int = 1

        override fun getItemId(position: Int): Long = items.getOrNull(position)?.id ?: position.toLong()

        override fun hasStableIds(): Boolean = true
    }
}
