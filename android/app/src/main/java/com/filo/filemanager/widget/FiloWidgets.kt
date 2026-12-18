package com.filo.filemanager.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.os.StatFs
import android.widget.RemoteViews
import com.filo.filemanager.MainActivity
import com.filo.filemanager.R
import java.util.Locale

class StorageWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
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
                setTextViewText(R.id.widget_storage_percent, "$pct%")
                setProgressBar(R.id.widget_storage_progress, 100, pct, false)
                setTextViewText(
                    R.id.widget_storage_subtitle,
                    String.format(Locale.US, "%.1f GB free of %.1f GB", freeGb, totalGb)
                )
                setOnClickPendingIntent(R.id.widget_storage_root, openIntent)
            }
            manager.updateAppWidget(id, views)
        }
    }
}

class QuickActionsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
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
                setOnClickPendingIntent(R.id.widget_btn_browse, launchIntent(201, "browse"))
                setOnClickPendingIntent(R.id.widget_btn_downloads, launchIntent(202, "downloads"))
                setOnClickPendingIntent(R.id.widget_btn_cleaner, launchIntent(203, "cleaner"))
            }
            manager.updateAppWidget(id, views)
        }
    }
}
