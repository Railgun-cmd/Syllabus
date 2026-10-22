package com.example.demo.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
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
import kotlin.math.abs

/**
 * 桌面小组件：5 天 × 节次网格，显示每天要上的课。
 * 用 Bitmap 绘制（RemoteViews 无法做动态布局），点击整块打开 App。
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
        private val DAYS = listOf("一", "二", "三", "四", "五", "六", "日")
        private val COLORS = intArrayOf(
            0xFF4A7BD8.toInt(), 0xFF3AA88A.toInt(), 0xFFE0873F.toInt(), 0xFF8070C8.toInt(),
            0xFFCC5A72.toInt(), 0xFF3E9BC2.toInt(), 0xFFB08A35.toInt(), 0xFF5C9270.toInt(),
        )

        /** 课程数据变化后主动刷新所有小组件 */
        fun refresh(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, ScheduleWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                val intent = Intent(context, ScheduleWidgetProvider::class.java)
                intent.action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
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

        // ---------- 日期工具 ----------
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

        private fun monthDay(epochDay: Long): String {
            val c = calOf(epochDay)
            return "${c.get(Calendar.DAY_OF_MONTH)}"
        }

        private fun weekOf(epochDay: Long, termStart: Long?): Int? {
            if (termStart == null) return null
            return (((epochDay - termStart) / 7) + 1).toInt()
        }

        // ---------- 绘制 ----------
        private fun buildBitmap(context: Context): Bitmap {
            val w = 1400
            val h = 760
            val headerH = 118
            val leftW = 74
            val periods = ClassTime.PERIOD_COUNT
            val rowH = (h - headerH).toFloat() / periods
            val colW = (w - leftW).toFloat() / 5f

            var meta: ScheduleMeta? = null
            var courses: List<Course> = emptyList()
            runCatching {
                ScheduleStore(context).load()?.let {
                    meta = it.meta
                    courses = it.courses
                }
            }

            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val cv = Canvas(bmp)
            cv.drawColor(0x00000000)

            val bg = Paint().apply { color = 0xF2FFFFFF.toInt() }
            cv.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 36f, 36f, bg)

            val tx = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2B2B2B.toInt() }
            val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8A8A8A.toInt() }

            val t0 = today()
            // 表头：今天 + 4 天
            for (i in 0 until 5) {
                val day = t0 + i
                val dow = dowOf(day)
                val cx = leftW + colW * (i + 0.5f)
                if (i == 0) {
                    tx.textSize = 40f
                    tx.color = 0xFFE53935.toInt()
                    tx.textAlign = Paint.Align.CENTER
                    cv.drawText("今天", cx, 46f, tx)
                    tx.textSize = 48f
                    cv.drawText(monthDay(day), cx, 96f, tx)
                    tx.color = 0xFF2B2B2B.toInt()
                } else {
                    sub.textSize = 30f
                    sub.textAlign = Paint.Align.CENTER
                    cv.drawText("周" + DAYS[dow - 1], cx, 46f, sub)
                    tx.textSize = 40f
                    tx.textAlign = Paint.Align.CENTER
                    cv.drawText(monthDay(day), cx, 96f, tx)
                }
            }

            // 节次列
            sub.textSize = 20f
            for (p in 1..periods) {
                val y = headerH + rowH * (p - 1) + rowH / 2 + 6
                sub.textAlign = Paint.Align.CENTER
                cv.drawText("$p", leftW / 2f, y, sub)
            }

            // 横线
            val line = Paint().apply { color = 0x14000000; strokeWidth = 2f }
            for (p in 0..periods) {
                val y = headerH + rowH * p
                cv.drawLine(leftW.toFloat(), y, w.toFloat(), y, line)
            }

            // 课程块
            val nameP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 22f
                isFakeBoldText = true
            }
            val rect = RectF()
            for (i in 0 until 5) {
                val day = t0 + i
                val dow = dowOf(day)
                val wk = weekOf(day, meta?.termStartEpochDay)
                courses.filter { c ->
                    !c.isOther && c.day == dow && c.periodStart >= 1 &&
                        (wk == null || c.activeInWeek(wk))
                }.sortedBy { it.periodStart }.forEach { c ->
                    val s = c.periodStart.coerceIn(1, periods)
                    val e = c.periodEnd.coerceIn(s, periods)
                    val x0 = leftW + colW * i + 4f
                    val x1 = leftW + colW * (i + 1) - 4f
                    val y0 = headerH + rowH * (s - 1) + 3f
                    val y1 = headerH + rowH * e - 3f
                    rect.set(x0, y0, x1, y1)
                    val cp = Paint().apply {
                        color = COLORS[abs(c.name.hashCode()) % COLORS.size]
                    }
                    cv.drawRoundRect(rect, 10f, 10f, cp)
                    // 课程名（每行 2 个字，最多 4 行）
                    nameP.textAlign = Paint.Align.LEFT
                    var text = c.name
                    var lineY = y0 + 26f
                    while (text.isNotEmpty() && lineY < y1 - 4f) {
                        val chunk = text.take(4)
                        text = text.drop(4)
                        cv.drawText(chunk, x0 + 8f, lineY, nameP)
                        lineY += 26f
                    }
                }
            }
            return bmp
        }
    }
}
