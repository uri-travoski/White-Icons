package app.whicons.changer

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView

class WidgetsActivity : Activity() {

    private var widgets: List<WidgetConfig> = emptyList()
    private lateinit var adapter: WidgetsAdapter
    private lateinit var tvEmpty: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_widgets)
        UiHelpers.setupDarkChrome(this, findViewById(R.id.root_widgets))

        findViewById<Button>(R.id.btn_widgets_back).setOnClickListener { finish() }
        tvEmpty = findViewById(R.id.tv_widgets_empty)

        val listView = findViewById<ListView>(R.id.list_widgets)
        adapter = WidgetsAdapter()
        listView.adapter = adapter
        listView.setOnItemClickListener { _, _, position, _ ->
            val cfg = widgets.getOrNull(position) ?: return@setOnItemClickListener
            val i = Intent(this, CustomizeActivity::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, cfg.appWidgetId)
                putExtra(CustomizeActivity.EXTRA_PKG, cfg.packageName)
                putExtra(CustomizeActivity.EXTRA_CLS, cfg.className)
                putExtra(CustomizeActivity.EXTRA_LABEL, cfg.label)
                putExtra(CustomizeActivity.EXTRA_ICON, cfg.iconName)
            }
            startActivity(i)
        }
    }

    override fun onResume() {
        super.onResume()
        loadWidgets()
    }

    private fun loadWidgets() {
        val mgr = AppWidgetManager.getInstance(this)
        val ids = mgr.getAppWidgetIds(ComponentName(this, WhiconWidgetProvider::class.java))
        val list = ArrayList<WidgetConfig>(ids.size)
        for (id in ids) {
            val cfg = PrefsStore.getWidget(this, id)
                ?: WidgetConfig(
                    appWidgetId = id,
                    packageName = "",
                    className = "",
                    iconName = "whicons",
                    label = "Unconfigured Widget #$id",
                    showLabel = true,
                    bgStyle = BgStyle.NONE,
                    iconSize = IconSize.NORMAL
                )
            list.add(cfg)
        }
        widgets = list
        adapter.notifyDataSetChanged()
        tvEmpty.visibility = if (widgets.isEmpty()) View.VISIBLE else View.GONE
    }

    private inner class WidgetsAdapter : BaseAdapter() {
        private val inflater = LayoutInflater.from(this@WidgetsActivity)

        override fun getCount(): Int = widgets.size
        override fun getItem(position: Int): WidgetConfig = widgets[position]
        override fun getItemId(position: Int): Long = widgets[position].appWidgetId.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: inflater.inflate(R.layout.item_widget_row, parent, false)
            val holder = (view.tag as? Holder) ?: Holder(view).also { view.tag = it }
            val cfg = widgets[position]

            holder.tvLabel.text = cfg.label.ifBlank { cfg.packageName.ifBlank { "Widget #${cfg.appWidgetId}" } }
            holder.tvDetail.text = if (cfg.packageName.isNotEmpty()) {
                "${IconPackStore.formatDisplayName(cfg.iconName)} • ${cfg.bgStyle.label} • ${cfg.packageName}"
            } else {
                "Tap to configure"
            }
            IconPackStore.loadWhiconThumbAsync(holder.ivIcon, assets, cfg.iconName)
            return view
        }
    }

    private class Holder(v: View) {
        val ivIcon: ImageView = v.findViewById(R.id.iv_widget_row_icon)
        val tvLabel: TextView = v.findViewById(R.id.tv_widget_row_label)
        val tvDetail: TextView = v.findViewById(R.id.tv_widget_row_detail)
    }
}
