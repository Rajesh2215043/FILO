package com.filo.filemanager.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.os.StatFs
import android.widget.RemoteViews
import com.filo.filemanager.MainActivity
import com.filo.filemanager.R
import com.filo.filemanager.data.appLanguageResourceContext

class StorageWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val strings = context.appLanguageResourceContext()
        val stat = runCatching { StatFs(Environment.getExternalStorageDirectory().absolutePath) }.getOrNull()
        val total = stat?.totalBytes ?: 1L
        val free = stat?.availableBytes ?: 0L
        val used = (total - free).coerceAtLeast(0L)
        val pct = ((used * 100L) / total.coerceAtLeast(1L)).toInt().coerceIn(0, 100)
        val freeGb = free / (1024.0 * 1024.0 * 1024.0)
        val totalGb = total / (1024.0 * 1024.0 * 1024.0)

        val openIntent = PendingIntent.getActivity(
            context,
            101,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("widget_target", "cleaner")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        for (id in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_storage).apply {
                setTextViewText(R.id.widget_storage_title, strings.getString(R.string.widget_storage_title))
                setTextViewText(R.id.widget_storage_percent, strings.getString(R.string.storage_percentage, pct))
                setProgressBar(R.id.widget_storage_progress, 100, pct, false)
                setTextViewText(
                    R.id.widget_storage_subtitle,
                    strings.getString(R.string.widget_storage_free, freeGb, totalGb)
                )
                setOnClickPendingIntent(R.id.widget_storage_root, openIntent)
            }
            manager.updateAppWidget(id, views)
        }
    }
}

class QuickActionsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val strings = context.appLanguageResourceContext()
        fun launchIntent(reqCode: Int, target: String): PendingIntent = PendingIntent.getActivity(
            context,
            reqCode,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("widget_target", target)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        for (id in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_quick_actions).apply {
                setTextViewText(R.id.widget_btn_browse, strings.getString(R.string.nav_browse))
                setTextViewText(R.id.widget_btn_downloads, strings.getString(R.string.cat_downloads))
                setTextViewText(R.id.widget_btn_cleaner, strings.getString(R.string.widget_quick_cleaner))
                setOnClickPendingIntent(R.id.widget_btn_browse, launchIntent(201, "browse"))
                setOnClickPendingIntent(R.id.widget_btn_downloads, launchIntent(202, "downloads"))
                setOnClickPendingIntent(R.id.widget_btn_cleaner, launchIntent(203, "cleaner"))
            }
            manager.updateAppWidget(id, views)
        }
    }
}

// Refresh already placed widgets after an in-app language change.
internal fun refreshFiloWidgets(context: Context) {
    val manager = AppWidgetManager.getInstance(context) ?: return
    val providers = listOf(StorageWidgetProvider::class.java, QuickActionsWidgetProvider::class.java)
    for (provider in providers) {
        val ids = manager.getAppWidgetIds(ComponentName(context, provider))
        if (ids.isNotEmpty()) {
            context.sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).apply {
                setClass(context, provider)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            })
        }
    }
}
