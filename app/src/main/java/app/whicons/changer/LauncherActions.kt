package app.whicons.changer

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle

object LauncherActions {

    fun buildLaunchIntent(context: Context, packageName: String, className: String): Intent {
        val direct = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(packageName, className)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        }
        if (context.packageManager.resolveActivity(direct, 0) != null) {
            return direct
        }
        return context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        } ?: direct
    }

    fun requestPinWidget(context: Context, config: WidgetConfig): Boolean {
        val mgr = AppWidgetManager.getInstance(context)
        if (!mgr.isRequestPinAppWidgetSupported) return false

        PrefsStore.savePendingWidget(context, config)
        PrefsStore.saveStyleDefaults(context, config.bgStyle, config.iconSize, config.showLabel)
        PrefsStore.saveAppIconOverride(context, config.packageName, config.className, config.iconName)

        val callbackIntent = Intent(context, WhiconWidgetProvider::class.java).apply {
            action = WhiconWidgetProvider.ACTION_WIDGET_PINNED
            putExtra(WhiconWidgetProvider.EXTRA_PKG, config.packageName)
            putExtra(WhiconWidgetProvider.EXTRA_CLS, config.className)
            putExtra(WhiconWidgetProvider.EXTRA_ICON, config.iconName)
            putExtra(WhiconWidgetProvider.EXTRA_LABEL, config.label)
            putExtra(WhiconWidgetProvider.EXTRA_SHOW_LABEL, config.showLabel)
            putExtra(WhiconWidgetProvider.EXTRA_BG_ID, config.bgStyle.id)
            putExtra(WhiconWidgetProvider.EXTRA_SIZE_ID, config.iconSize.id)
        }
        val flags = if (Build.VERSION.SDK_INT >= 31) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val successCallback = PendingIntent.getBroadcast(
            context,
            (System.currentTimeMillis() and 0x7FFFFFFF).toInt(),
            callbackIntent,
            flags
        )
        val provider = ComponentName(context, WhiconWidgetProvider::class.java)
        val preview = WhiconWidgetProvider.buildRemoteViews(context, config)
        val extras = Bundle().apply {
            putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, preview)
        }
        return mgr.requestPinAppWidget(provider, extras, successCallback)
    }

    fun requestPinShortcut(
        context: Context,
        packageName: String,
        className: String,
        label: String,
        iconName: String,
        bgStyle: BgStyle,
        iconSize: IconSize
    ): Boolean {
        val mgr = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!mgr.isRequestPinShortcutSupported) return false

        PrefsStore.saveStyleDefaults(context, bgStyle, iconSize, true)
        PrefsStore.saveAppIconOverride(context, packageName, className, iconName)

        val adaptiveBmp = IconPackStore.renderCompositeIcon(
            context = context,
            iconName = iconName,
            bgStyle = bgStyle,
            iconSize = iconSize,
            outputPx = 192,
            forceDarkPlateForAdaptive = true
        ) ?: return false

        val icon = Icon.createWithAdaptiveBitmap(adaptiveBmp)
        val shortcutId = "wh_${packageName}_${System.currentTimeMillis()}"
        val shortLabel = label.ifBlank { packageName }

        val directIntent = buildLaunchIntent(context, packageName, className)
        return try {
            val info = ShortcutInfo.Builder(context, shortcutId)
                .setShortLabel(shortLabel)
                .setIcon(icon)
                .setIntent(directIntent)
                .build()
            mgr.requestPinShortcut(info, null)
        } catch (_: Exception) {
            // Fallback for OEMs that disallow cross-package shortcut intents
            val trampoline = Intent(context, TrampolineActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra(TrampolineActivity.EXTRA_PKG, packageName)
                putExtra(TrampolineActivity.EXTRA_CLS, className)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            val info = ShortcutInfo.Builder(context, shortcutId)
                .setShortLabel(shortLabel)
                .setIcon(icon)
                .setIntent(trampoline)
                .build()
            mgr.requestPinShortcut(info, null)
        }
    }
}
