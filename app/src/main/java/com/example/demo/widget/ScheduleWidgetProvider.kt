package com.example.demo.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.widget.RemoteViews
import com.example.demo.MainActivity
import com.example.demo.R
import com.example.demo.data.ClassTime
import com.example.demo.data.Course
import com.example.demo.data.ScheduleMeta
import com.example.demo.data.ScheduleStore
import java.util.Calendar

/**
 * 桌面小组件：左右两栏「今天 / 明天」，列出当天课程（名称 + 地点 + 时间）。
 * 用 Bitmap 绘制，点击整块打开 App。
 */
class ScheduleWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        Thread {
            try {
                val bitmap = buildBitmap(context)
                ids.forEach { id ->
                    val rv = RemoteViews(context.packageName, R.layout.widget_schedule)
                    rv.setImageViewBitmap(R.id.widgetImage, bitmap)
                    rv.setOnClickPendingIntent(R.id.widgetRoot, openApp(context))
                    mgr.updateAppWidget(id, rv)
                }
            } catch (_: Exception) {
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        private const val W = 1400
        private const val H = 620
        private val ACCENT = 0xFF2F6FD0.toInt()
        private val TEXT = 0xFF2B2B2B.toInt()
        private val GREY = 0xFF8A8A8A.toInt()
        private val LINE = 0x22000000.toInt()

        fun refresh(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, ScheduleWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                val intent = Intent(context, ScheduleWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            }
        }

        private fun openApp(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            return PendingIntent.getActivity(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        // ---------- 日期 ----------
        private fun zoneOff(): Int {
            val c = Calendar.getInstance()
            return c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET)
        }

        private fun today(): Long {
            val c = Calendar.getInstance()
            val off = zoneOff()
            c.set(Calendar.HOUR_OF_DAY, 0)
            c.set(Calendar.MINUTE, 0)
            c.set(Calendar.SECOND, 0)
            c.set(Calendar.MILLISECOND, 0)
            return (c.timeInMillis + off) / 86_400_000L
        }

        private fun calOf(epochDay: Long): Calendar {
            val c = Calendar.getInstance()
            c.timeInMillis = epochDay * 86_400_000L - zoneOff()
            return c
        }

        private fun dowOf(epochDay: Long): Int {
            val d = calOf(epochDay).get(Calendar.DAY_OF_WEEK)
            return if (d == Calendar.SUNDAY) 7 else d - 1
        }

        private fun weekOf(epochDay: Long, termStart: Long?): Int? {
            if (termStart == null) return null
            return (((epochDay - termStart) / 7) + 1).toInt()
        }

        private fun md(epochDay: Long): String {
            val c = calOf(epochDay)
            return "%d.%d".format(c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        }

        // ---------- 绘制 ----------
        private fun buildBitmap(context: Context): Bitmap {
            var meta: ScheduleMeta? = null
            var courses: List<Course> = emptyList()
            runCatching {
                ScheduleStore(context).load()?.let {
                    meta = it.meta
                    courses = it.courses
                }
            }

            val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
            val cv = Canvas(bmp)
            val bg = Paint().apply { color = 0xFFF7F8FA.toInt() }
            cv.drawRoundRect(RectF(0f, 0f, W.toFloat(), H.toFloat()), 40f, 40f, bg)

            val t0 = today()
            val t1 = t0 + 1
            val title = meta?.className?.takeIf { it.isNotBlank() } ?: "狮课表"

            // 顶部：左标题 / 右日期
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = TEXT
                textSize = 56f
                isFakeBoldText = true
            }
            cv.drawText(title, 40f, 96f, tp)

            val wk = weekOf(t0, meta?.termStartEpochDay)
            val right = buildString {
                append(md(t0))
                if (wk != null) append("  第${wk}周")
                append("  周" + "一二三四五六日"[dowOf(t0) - 1])
            }
            val rp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = GREY
                textSize = 42f
                textAlign = Paint.Align.RIGHT
            }
            cv.drawText(right, W - 40f, 96f, rp)

            // 中间竖分隔
            val ln = Paint().apply { color = LINE; strokeWidth = 2f }
            cv.drawLine(W / 2f, 140f, W / 2f, H - 26f, ln)

            // 两栏
            drawColumn(cv, courses, meta?.termStartEpochDay, t0, 40f, "今天", W / 2f - 40f)
            drawColumn(cv, courses, meta?.termStartEpochDay, t1, W / 2f + 40f, "明天", W / 2f - 60f)

            return bmp
        }

        private fun drawColumn(
            cv: Canvas,
            courses: List<Course>,
            termStart: Long?,
            day: Long,
            x0: Float,
            label: String,
            maxWidth: Float,
        ) {
            val dow = dowOf(day)
            val wk = weekOf(day, termStart)
            val head = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = GREY
                textSize = 42f
            }
            cv.drawText(label, x0, 192f, head)

            val list = courses.filter { c ->
                !c.isOther && c.day == dow && c.periodStart >= 1 &&
                    (wk == null || c.activeInWeek(wk))
            }.sortedBy { it.periodStart }

            if (list.isEmpty()) {
                val empty = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = GREY
                    textSize = 40f
                }
                cv.drawText("${label}暂无课程", x0 + 12f, 340f, empty)
                return
            }

            val nameP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = TEXT
                textSize = 50f
                isFakeBoldText = true
            }
            val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = GREY
                textSize = 36f
            }
            val bar = RectF()
            var y = 226f
            for (c in list.take(3)) {
                if (y > H - 96f) break
                val color = 0xFF2F6FD0.toInt()
                bar.set(x0, y, x0 + 10f, y + 150f)
                cv.drawRoundRect(bar, 4f, 4f, Paint().apply { this.color = color })

                cv.drawText(c.name, x0 + 26f, y + 50f, nameP)
                val loc = listOf(c.campus, c.room).filter { it.isNotBlank() }.joinToString(" ")
                if (loc.isNotBlank()) {
                    val short = if (loc.length > 11) loc.take(11) + "…" else loc
                    cv.drawText(short, x0 + 26f, y + 100f, subP)
                }
                val time = "${ClassTime.start(c.periodStart)} - ${ClassTime.end(c.periodEnd)}"
                cv.drawText(time, x0 + 26f, y + 144f, subP)
                y += 178f
            }
        }
    }
}
