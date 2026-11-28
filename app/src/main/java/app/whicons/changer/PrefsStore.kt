package app.whicons.changer

import android.content.Context
import android.content.SharedPreferences

object PrefsStore {
    private const val PREFS_NAME = "whicons_prefs"
    private const val KEY_WIDGET_PREFIX = "widget_"
    private const val KEY_OVERRIDE_PREFIX = "ovr_"
    private const val KEY_PENDING_WIDGET = "pending_widget"
    private const val KEY_PENDING_TS = "pending_widget_ts"
    private const val KEY_DEF_BG = "def_bg"
    private const val KEY_DEF_SIZE = "def_size"
    private const val KEY_DEF_SHOW_LABEL = "def_show_label"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveWidget(context: Context, config: WidgetConfig) {
        prefs(context).edit()
            .putString(KEY_WIDGET_PREFIX + config.appWidgetId, encodeWidget(config))
            .apply()
    }

    fun getWidget(context: Context, appWidgetId: Int): WidgetConfig? {
        val raw = prefs(context).getString(KEY_WIDGET_PREFIX + appWidgetId, null) ?: return null
        return decodeWidget(appWidgetId, raw)
    }

    fun deleteWidget(context: Context, appWidgetId: Int) {
        prefs(context).edit().remove(KEY_WIDGET_PREFIX + appWidgetId).apply()
    }

    fun savePendingWidget(context: Context, config: WidgetConfig) {
        prefs(context).edit()
            .putString(KEY_PENDING_WIDGET, encodeWidget(config))
            .putLong(KEY_PENDING_TS, System.currentTimeMillis())
            .apply()
    }

    fun consumeFreshPendingWidget(context: Context, appWidgetId: Int): WidgetConfig? {
        val p = prefs(context)
        val raw = p.getString(KEY_PENDING_WIDGET, null) ?: return null
        val ts = p.getLong(KEY_PENDING_TS, 0L)
        if (System.currentTimeMillis() - ts > 60_000L) {
            p.edit().remove(KEY_PENDING_WIDGET).remove(KEY_PENDING_TS).apply()
            return null
        }
        val cfg = decodeWidget(appWidgetId, raw) ?: return null
        p.edit()
            .putString(KEY_WIDGET_PREFIX + appWidgetId, encodeWidget(cfg))
            .remove(KEY_PENDING_WIDGET)
            .remove(KEY_PENDING_TS)
            .apply()
        return cfg
    }

    fun saveAppIconOverride(context: Context, packageName: String, className: String, iconName: String) {
        prefs(context).edit()
            .putString("$KEY_OVERRIDE_PREFIX$packageName/$className", iconName)
            .apply()
    }

    fun getAppIconOverride(context: Context, packageName: String, className: String): String? =
        prefs(context).getString("$KEY_OVERRIDE_PREFIX$packageName/$className", null)

    fun saveStyleDefaults(context: Context, bgStyle: BgStyle, iconSize: IconSize, showLabel: Boolean) {
        prefs(context).edit()
            .putInt(KEY_DEF_BG, bgStyle.id)
            .putInt(KEY_DEF_SIZE, iconSize.id)
            .putBoolean(KEY_DEF_SHOW_LABEL, showLabel)
            .apply()
    }

    fun getDefaultBg(context: Context): BgStyle =
        BgStyle.fromId(prefs(context).getInt(KEY_DEF_BG, BgStyle.SQUIRCLE.id))

    fun getDefaultSize(context: Context): IconSize =
        IconSize.fromId(prefs(context).getInt(KEY_DEF_SIZE, IconSize.NORMAL.id))

    fun getDefaultShowLabel(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DEF_SHOW_LABEL, true)

    private fun sanitize(value: String): String =
        value.replace("\t", " ").replace("\n", " ")

    private fun encodeWidget(c: WidgetConfig): String = listOf(
        sanitize(c.packageName),
        sanitize(c.className),
        sanitize(c.iconName),
        sanitize(c.label),
        if (c.showLabel) "1" else "0",
        c.bgStyle.id.toString(),
        c.iconSize.id.toString()
    ).joinToString("\t")

    private fun decodeWidget(appWidgetId: Int, raw: String): WidgetConfig? {
        val parts = raw.split('\t')
        if (parts.size < 7) return null
        return WidgetConfig(
            appWidgetId = appWidgetId,
            packageName = parts[0],
            className = parts[1],
            iconName = parts[2],
            label = parts[3],
            showLabel = parts[4] == "1",
            bgStyle = BgStyle.fromId(parts[5].toIntOrNull() ?: 0),
            iconSize = IconSize.fromId(parts[6].toIntOrNull() ?: 1)
        )
    }
}
