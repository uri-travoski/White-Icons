package app.whicons.changer

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

class WhiconWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_WIDGET_PINNED) {
            val appWidgetId = intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID
            )
            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                val pkg = intent.getStringExtra(EXTRA_PKG)
                val cls = intent.getStringExtra(EXTRA_CLS)
                val icon = intent.getStringExtra(EXTRA_ICON)
                val label = intent.getStringExtra(EXTRA_LABEL)
                if (!pkg.isNullOrEmpty() && !cls.isNullOrEmpty() && !icon.isNullOrEmpty()) {
                    val cfg = WidgetConfig(
                        appWidgetId = appWidgetId,
                        packageName = pkg,
                        className = cls,
                        iconName = icon,
                        label = label ?: "",
                        showLabel = intent.getBooleanExtra(EXTRA_SHOW_LABEL, true),
                        bgStyle = BgStyle.fromId(intent.getIntExtra(EXTRA_BG_ID, BgStyle.NONE.id)),
                        iconSize = IconSize.fromId(intent.getIntExtra(EXTRA_SIZE_ID, IconSize.NORMAL.id))
                    )
                    PrefsStore.saveWidget(context, cfg)
                } else if (PrefsStore.getWidget(context, appWidgetId) == null) {
                    PrefsStore.consumeFreshPendingWidget(context, appWidgetId)
                }
                updateWidget(context, AppWidgetManager.getInstance(context), appWidgetId)
            }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            if (PrefsStore.getWidget(context, appWidgetId) == null) {
                PrefsStore.consumeFreshPendingWidget(context, appWidgetId)
            }
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            PrefsStore.deleteWidget(context, appWidgetId)
        }
    }

    companion object {
        const val ACTION_WIDGET_PINNED = "app.whicons.changer.ACTION_WIDGET_PINNED"
        const val EXTRA_PKG = "extra_pkg"
        const val EXTRA_CLS = "extra_cls"
        const val EXTRA_ICON = "extra_icon"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_SHOW_LABEL = "extra_show_label"
        const val EXTRA_BG_ID = "extra_bg_id"
        const val EXTRA_SIZE_ID = "extra_size_id"

        fun buildRemoteViews(context: Context, cfg: WidgetConfig?): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_whicon)
            if (cfg == null) {
                views.setImageViewResource(R.id.widget_icon, R.drawable.widget_preview)
                views.setTextViewText(R.id.widget_label, "Tap to set")
                views.setViewVisibility(R.id.widget_label, View.VISIBLE)
                return views
            }

            val bmp = IconPackStore.renderCompositeIcon(
                context = context,
                iconName = cfg.iconName,
                bgStyle = cfg.bgStyle,
                iconSize = cfg.iconSize,
                outputPx = 144,
                forceDarkPlateForAdaptive = false
            )
            if (bmp != null) {
                views.setImageViewBitmap(R.id.widget_icon, bmp)
            } else {
                views.setImageViewResource(R.id.widget_icon, R.drawable.widget_preview)
            }

            if (cfg.showLabel && cfg.label.isNotBlank()) {
                views.setTextViewText(R.id.widget_label, cfg.label)
                views.setViewVisibility(R.id.widget_label, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_label, View.GONE)
            }
            return views
        }

        fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val cfg = PrefsStore.getWidget(context, appWidgetId)
            val views = buildRemoteViews(context, cfg)

            if (cfg == null) {
                val cfgIntent = Intent(context, WidgetConfigActivity::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pi = PendingIntent.getActivity(
                    context,
                    appWidgetId,
                    cfgIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_root, pi)
                appWidgetManager.updateAppWidget(appWidgetId, views)
                return
            }

            val launchIntent = LauncherActions.buildLaunchIntent(context, cfg.packageName, cfg.className)
            val pi = PendingIntent.getActivity(
                context,
                appWidgetId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pi)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
