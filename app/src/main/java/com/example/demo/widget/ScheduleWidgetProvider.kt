package com.example.demo.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.example.demo.MainActivity
import com.example.demo.R
import com.example.demo.data.DateUtil
import com.example.demo.data.ScheduleStore

/**
 * 原生可滚动「今天 / 明天」双栏桌面小组件：
 * - 使用系统原生 TextView + ListView，字体 100% 锐利且支持上下滑动查看全部课程；
 * - 「今天」自动置顶正在上/未上的课程，已上完的沉到底部；
 * - 点击顶栏或任意课程均可直接打开 App。
 */
class ScheduleWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        updateWidgets(context, mgr, ids)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        mgr: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        updateWidgets(context, mgr, intArrayOf(appWidgetId))
    }

    private fun updateWidgets(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        val appCtx = context.applicationContext
        Thread {
            try {
                val snap = runCatching { ScheduleStore(appCtx).load() }.getOrNull()
                val meta = snap?.meta
                val today = DateUtil.today()
                val wk = DateUtil.weekOf(today, meta?.termStartEpochDay)
                val dowLabel = "周" + "一二三四五六日"[DateUtil.dowOf(today) - 1]
                val dateText = "${DateUtil.monthOf(today)}月${DateUtil.dayOfMonthOf(today)}日 $dowLabel"
                val title = meta?.className?.takeIf { it.isNotBlank() } ?: "狮课表"

                val todayCount = ScheduleWidgetService.loadEntriesForDay(appCtx, 0).size
                val tomorrowCount = ScheduleWidgetService.loadEntriesForDay(appCtx, 1).size

                val headerClickPi = openAppPendingIntent(appCtx, mutable = false)
                val listItemTemplatePi = openAppPendingIntent(appCtx, mutable = true)

                ids.forEach { appWidgetId ->
                    val rv = RemoteViews(appCtx.packageName, R.layout.widget_schedule)

                    rv.setTextViewText(R.id.widgetTitle, title)
                    rv.setTextViewText(R.id.widgetDate, dateText)
                    if (wk != null && wk >= 1) {
                        rv.setViewVisibility(R.id.widgetWeek, View.VISIBLE)
                        rv.setTextViewText(R.id.widgetWeek, "第${wk}周")
                    } else {
                        rv.setViewVisibility(R.id.widgetWeek, View.GONE)
                    }

                    rv.setTextViewText(R.id.todayCount, if (todayCount > 0) "${todayCount}项" else "")
                    rv.setTextViewText(R.id.tomorrowCount, if (tomorrowCount > 0) "${tomorrowCount}项" else "")

                    val todayIntent = Intent(appCtx, ScheduleWidgetService::class.java).apply {
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                        putExtra(ScheduleWidgetService.EXTRA_DAY_OFFSET, 0)
                        data = Uri.parse("lionschedule://widget/$appWidgetId/0")
                    }
                    val tomorrowIntent = Intent(appCtx, ScheduleWidgetService::class.java).apply {
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                        putExtra(ScheduleWidgetService.EXTRA_DAY_OFFSET, 1)
                        data = Uri.parse("lionschedule://widget/$appWidgetId/1")
                    }

                    @Suppress("DEPRECATION")
                    rv.setRemoteAdapter(R.id.listToday, todayIntent)
                    @Suppress("DEPRECATION")
                    rv.setRemoteAdapter(R.id.listTomorrow, tomorrowIntent)

                    rv.setEmptyView(R.id.listToday, R.id.emptyToday)
                    rv.setEmptyView(R.id.listTomorrow, R.id.emptyTomorrow)

                    rv.setOnClickPendingIntent(R.id.widgetHeader, headerClickPi)
                    rv.setOnClickPendingIntent(R.id.emptyToday, headerClickPi)
                    rv.setOnClickPendingIntent(R.id.emptyTomorrow, headerClickPi)
                    rv.setPendingIntentTemplate(R.id.listToday, listItemTemplatePi)
                    rv.setPendingIntentTemplate(R.id.listTomorrow, listItemTemplatePi)

                    mgr.updateAppWidget(appWidgetId, rv)
                }

                @Suppress("DEPRECATION")
                mgr.notifyAppWidgetViewDataChanged(ids, R.id.listToday)
                @Suppress("DEPRECATION")
                mgr.notifyAppWidgetViewDataChanged(ids, R.id.listTomorrow)
            } catch (e: Exception) {
                Log.w(TAG, "native widget update failed", e)
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        private const val TAG = "ScheduleWidget"

        fun refresh(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, ScheduleWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                val intent = Intent(context, ScheduleWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
                @Suppress("DEPRECATION")
                mgr.notifyAppWidgetViewDataChanged(ids, R.id.listToday)
                @Suppress("DEPRECATION")
                mgr.notifyAppWidgetViewDataChanged(ids, R.id.listTomorrow)
            }
        }

        private fun openAppPendingIntent(context: Context, mutable: Boolean): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val mutability = if (mutable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_IMMUTABLE
            }
            return PendingIntent.getActivity(
                context,
                if (mutable) 1 else 0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or mutability,
            )
        }
    }
}
