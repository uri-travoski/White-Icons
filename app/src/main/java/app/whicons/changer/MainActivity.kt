package app.whicons.changer

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private enum class FilterMode { ALL, MATCHED, UNMATCHED }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val loaderExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "whicon-app-loader").apply { isDaemon = true }
    }

    private var allApps: List<InstalledApp> = emptyList()
    private var filteredApps: List<InstalledApp> = emptyList()
    private var filterMode = FilterMode.ALL
    private var query = ""

    private var configWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var shortcutResultMode = false
    private var preselectedIcon: String? = null

    private lateinit var adapter: AppListAdapter
    private lateinit var progress: ProgressBar
    private lateinit var emptyView: TextView
    private lateinit var btnWidgets: Button
    private lateinit var btnUpdate: Button
    private lateinit var tabAll: TextView
    private lateinit var tabMatched: TextView
    private lateinit var tabUnmatched: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        UiHelpers.setupDarkChrome(this, findViewById(R.id.root_main))

        configWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        shortcutResultMode = intent.getBooleanExtra(EXTRA_SHORTCUT_MODE, false)

        val titleView = findViewById<TextView>(R.id.tv_title)
        val subtitleView = findViewById<TextView>(R.id.tv_subtitle)
        val versionBadge = findViewById<TextView>(R.id.tv_version_badge)
        val actionRow = findViewById<View>(R.id.row_header_actions)
        val btnIcons = findViewById<Button>(R.id.btn_browse_icons)
        btnWidgets = findViewById(R.id.btn_widgets)
        btnUpdate = findViewById(R.id.btn_update)
        progress = findViewById(R.id.progress_apps)
        emptyView = findViewById(R.id.tv_empty)
        tabAll = findViewById(R.id.tab_all)
        tabMatched = findViewById(R.id.tab_matched)
        tabUnmatched = findViewById(R.id.tab_unmatched)

        versionBadge.text = "v${AppUpdater.getCurrentVersionName(this)}"

        when {
            configWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID -> {
                titleView.text = "Select App for Widget"
                subtitleView.text = "Pick an app to customize with a Whicons icon"
                actionRow.visibility = View.GONE
            }
            shortcutResultMode -> {
                titleView.text = "Select App for Shortcut"
                subtitleView.text = "Pick an app to create a Whicons shortcut"
                actionRow.visibility = View.GONE
            }
        }

        btnIcons.setOnClickListener {
            startActivityForResult(
                Intent(this, IconPickerActivity::class.java),
                REQ_PICK_ICON_GLOBAL
            )
        }
        btnWidgets.setOnClickListener {
            startActivity(Intent(this, WidgetsActivity::class.java))
        }
        btnUpdate.setOnClickListener {
            AppUpdater.checkForUpdate(this) { checking ->
                btnUpdate.isEnabled = !checking
                btnUpdate.text = if (checking) "Checking..." else "Update"
            }
        }

        val listView = findViewById<ListView>(R.id.list_apps)
        adapter = AppListAdapter()
        listView.adapter = adapter
        listView.setOnItemClickListener { _, _, position, _ ->
            val app = filteredApps.getOrNull(position) ?: return@setOnItemClickListener
            val i = Intent(this, CustomizeActivity::class.java).apply {
                putExtra(CustomizeActivity.EXTRA_PKG, app.packageName)
                putExtra(CustomizeActivity.EXTRA_CLS, app.className)
                putExtra(CustomizeActivity.EXTRA_LABEL, app.label)
                putExtra(CustomizeActivity.EXTRA_MATCHED_ICON, app.matchedIcon)
                putExtra(CustomizeActivity.EXTRA_ICON, preselectedIcon ?: app.activeIcon)
                if (configWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, configWidgetId)
                }
                if (shortcutResultMode) {
                    putExtra(EXTRA_SHORTCUT_MODE, true)
                }
            }
            preselectedIcon = null
            if (configWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID || shortcutResultMode) {
                startActivityForResult(i, REQ_CUSTOMIZE_RESULT)
            } else {
                startActivity(i)
            }
        }

        findViewById<EditText>(R.id.et_search_apps).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim()?.lowercase(Locale.ROOT) ?: ""
                applyFilter()
            }
        })

        tabAll.setOnClickListener { setFilterMode(FilterMode.ALL) }
        tabMatched.setOnClickListener { setFilterMode(FilterMode.MATCHED) }
        tabUnmatched.setOnClickListener { setFilterMode(FilterMode.UNMATCHED) }
        updateTabStyles()
        loadInstalledApps()
        AppUpdater.handleInstallIntent(this, intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        AppUpdater.handleInstallIntent(this, intent)
    }

    override fun onResume() {
        super.onResume()
        updateWidgetCountBadge()
        if (allApps.isNotEmpty()) {
            // Refresh any newly saved per-app custom overrides
            allApps = allApps.map { app ->
                val ovr = PrefsStore.getAppIconOverride(this, app.packageName, app.className)
                if (ovr != app.customIcon) app.copy(customIcon = ovr) else app
            }
            applyFilter()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CUSTOMIZE_RESULT) {
            if (resultCode == RESULT_OK) {
                setResult(RESULT_OK, data)
                finish()
            }
        } else if (requestCode == REQ_PICK_ICON_GLOBAL && resultCode == RESULT_OK) {
            val picked = data?.getStringExtra(IconPickerActivity.EXTRA_SELECTED_ICON)
            if (!picked.isNullOrEmpty()) {
                preselectedIcon = picked
                val nice = IconPackStore.formatDisplayName(picked)
                findViewById<TextView>(R.id.tv_subtitle).text =
                    "Selected icon: $nice — tap an app"
                Toast.makeText(this, "Selected '$nice' — tap an app to apply", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updateWidgetCountBadge() {
        if (configWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID || shortcutResultMode) return
        val mgr = AppWidgetManager.getInstance(this)
        val ids = mgr.getAppWidgetIds(ComponentName(this, WhiconWidgetProvider::class.java))
        btnWidgets.text = if (ids.isNotEmpty()) "Widgets (${ids.size})" else "Widgets"
    }

    private fun setFilterMode(mode: FilterMode) {
        if (filterMode == mode) return
        filterMode = mode
        updateTabStyles()
        applyFilter()
    }

    private fun updateTabStyles() {
        fun style(tv: TextView, selected: Boolean) {
            tv.setBackgroundResource(if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip)
            tv.setTextColor(if (selected) 0xFFFFFFFF.toInt() else 0xFF949BB0.toInt())
        }
        style(tabAll, filterMode == FilterMode.ALL)
        style(tabMatched, filterMode == FilterMode.MATCHED)
        style(tabUnmatched, filterMode == FilterMode.UNMATCHED)
    }

    private fun loadInstalledApps() {
        progress.visibility = View.VISIBLE
        loaderExecutor.execute {
            val pm = packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(mainIntent, 0)
            val packages = HashSet<String>(resolved.size)
            val rawList = ArrayList<Triple<String, String, String>>(resolved.size)
            val seen = HashSet<String>(resolved.size)

            for (ri in resolved) {
                val ai = ri.activityInfo ?: continue
                if (ai.packageName == packageName) continue
                val key = "${ai.packageName}/${ai.name}"
                if (!seen.add(key)) continue
                val label = ri.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
                    ?: ai.packageName
                packages.add(ai.packageName)
                rawList.add(Triple(label, ai.packageName, ai.name))
            }

            val (exactMap, pkgMap) = IconPackStore.matchInstalledApps(assets, packages)
            val list = rawList.map { (label, pkg, cls) ->
                val match = exactMap["$pkg/$cls"] ?: pkgMap[pkg]
                val overrideIcon = PrefsStore.getAppIconOverride(this, pkg, cls)
                InstalledApp(
                    label = label,
                    packageName = pkg,
                    className = cls,
                    matchedIcon = match,
                    customIcon = overrideIcon
                )
            }.sortedBy { it.label.lowercase(Locale.ROOT) }

            mainHandler.post {
                allApps = list
                progress.visibility = View.GONE
                applyFilter()
            }
        }
    }

    private fun applyFilter() {
        filteredApps = allApps.filter { app ->
            val modeOk = when (filterMode) {
                FilterMode.ALL -> true
                FilterMode.MATCHED -> app.activeIcon != null
                FilterMode.UNMATCHED -> app.activeIcon == null
            }
            if (!modeOk) return@filter false
            if (query.isEmpty()) return@filter true
            app.label.lowercase(Locale.ROOT).contains(query) ||
                app.packageName.lowercase(Locale.ROOT).contains(query)
        }
        adapter.notifyDataSetChanged()
        emptyView.visibility = if (filteredApps.isEmpty() && progress.visibility != View.VISIBLE) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        loaderExecutor.shutdownNow()
    }

    private inner class AppListAdapter : BaseAdapter() {
        private val inflater = LayoutInflater.from(this@MainActivity)

        override fun getCount(): Int = filteredApps.size
        override fun getItem(position: Int): InstalledApp = filteredApps[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: inflater.inflate(R.layout.item_app_row, parent, false)
            val holder = (view.tag as? Holder) ?: Holder(view).also { view.tag = it }
            val item = filteredApps[position]

            holder.tvName.text = item.label
            holder.tvPkg.text = item.packageName
            IconPackStore.loadAppIconAsync(holder.ivOrig, packageManager, item.packageName, item.className)

            val iconName = item.activeIcon
            if (iconName != null) {
                holder.ivWhicon.visibility = View.VISIBLE
                holder.tvPickHint.visibility = View.GONE
                IconPackStore.loadWhiconThumbAsync(holder.ivWhicon, assets, iconName)
                holder.tvMatchTag.text = if (item.customIcon != null) {
                    "Custom: ${IconPackStore.formatDisplayName(iconName)}"
                } else {
                    "Match: ${IconPackStore.formatDisplayName(iconName)}"
                }
                holder.tvMatchTag.setTextColor(0xFF6BA4FF.toInt())
            } else {
                holder.ivWhicon.tag = null
                holder.ivWhicon.setImageDrawable(null)
                holder.ivWhicon.visibility = View.GONE
                holder.tvPickHint.visibility = View.VISIBLE
                holder.tvMatchTag.text = "Tap to pick Whicons icon"
                holder.tvMatchTag.setTextColor(0xFF7D8499.toInt())
            }
            return view
        }
    }

    private class Holder(v: View) {
        val ivOrig: ImageView = v.findViewById(R.id.iv_orig_icon)
        val tvName: TextView = v.findViewById(R.id.tv_app_name)
        val tvPkg: TextView = v.findViewById(R.id.tv_app_pkg)
        val tvMatchTag: TextView = v.findViewById(R.id.tv_match_tag)
        val ivWhicon: ImageView = v.findViewById(R.id.iv_whicon_preview)
        val tvPickHint: TextView = v.findViewById(R.id.tv_pick_hint)
    }

    companion object {
        const val EXTRA_SHORTCUT_MODE = "extra_shortcut_mode"
        private const val REQ_CUSTOMIZE_RESULT = 101
        private const val REQ_PICK_ICON_GLOBAL = 102
    }
}
