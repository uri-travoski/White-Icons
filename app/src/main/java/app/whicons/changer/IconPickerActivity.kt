package app.whicons.changer

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import java.util.concurrent.Executors

class IconPickerActivity : Activity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val indexExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "whicon-index").apply { isDaemon = true }
    }

    private var allIcons: List<String> = emptyList()
    private var latestIcons: List<String> = emptyList()
    private var displayedIcons: List<String> = emptyList()

    private var selectedCategory = "All"
    private var searchQuery = ""

    private lateinit var adapter: IconGridAdapter
    private lateinit var tvCount: TextView
    private val categoryViews = LinkedHashMap<String, TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_icon_picker)
        UiHelpers.setupDarkChrome(this, findViewById(R.id.root_picker))

        findViewById<Button>(R.id.btn_picker_back).setOnClickListener { finish() }
        tvCount = findViewById(R.id.tv_picker_count)

        val grid = findViewById<GridView>(R.id.grid_icons)
        adapter = IconGridAdapter()
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, position, _ ->
            val name = displayedIcons.getOrNull(position) ?: return@setOnItemClickListener
            setResult(RESULT_OK, Intent().putExtra(EXTRA_SELECTED_ICON, name))
            finish()
        }

        buildCategoryChips(findViewById(R.id.strip_categories))

        val initial = intent.getStringExtra(EXTRA_INITIAL_QUERY)?.trim().orEmpty()
        val etSearch = findViewById<EditText>(R.id.et_search_icons)
        if (initial.isNotEmpty()) {
            searchQuery = initial.lowercase(Locale.ROOT)
            etSearch.setText(initial)
            etSearch.setSelection(initial.length)
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString()?.trim()?.lowercase(Locale.ROOT) ?: ""
                applyFilter()
            }
        })

        indexExecutor.execute {
            val all = IconPackStore.getAllIconNames(assets)
            val latest = IconPackStore.getLatestIconNames(assets)
            mainHandler.post {
                allIcons = all
                latestIcons = latest
                applyFilter()
            }
        }
    }

    private fun buildCategoryChips(container: LinearLayout) {
        val cats = ArrayList<String>(30).apply {
            add("All")
            add("Latest")
            add("#")
            for (c in 'A'..'Z') add(c.toString())
        }
        val padH = UiHelpers.dp(container, 12)
        val padV = UiHelpers.dp(container, 6)
        val marginEnd = UiHelpers.dp(container, 6)

        for (cat in cats) {
            val tv = TextView(this).apply {
                text = cat
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(padH, padV, padH, padV)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    rightMargin = marginEnd
                }
                setOnClickListener {
                    selectedCategory = cat
                    updateChipStyles()
                    applyFilter()
                }
            }
            categoryViews[cat] = tv
            container.addView(tv)
        }
        updateChipStyles()
    }

    private fun updateChipStyles() {
        for ((cat, tv) in categoryViews) {
            val sel = cat == selectedCategory
            tv.setBackgroundResource(if (sel) R.drawable.bg_chip_selected else R.drawable.bg_chip)
            tv.setTextColor(if (sel) 0xFFFFFFFF.toInt() else 0xFF949BB0.toInt())
        }
    }

    private fun applyFilter() {
        val base = when (selectedCategory) {
            "All" -> allIcons
            "Latest" -> latestIcons
            "#" -> allIcons.filter { it.isNotEmpty() && !it[0].isLetter() }
            else -> {
                val ch = selectedCategory[0].lowercaseChar()
                allIcons.filter { it.isNotEmpty() && it[0].lowercaseChar() == ch }
            }
        }
        displayedIcons = if (searchQuery.isEmpty()) {
            base
        } else {
            val qSpace = searchQuery.replace(' ', '_')
            base.filter { name ->
                name.contains(searchQuery) || name.contains(qSpace)
            }
        }
        tvCount.text = "${displayedIcons.size} icons"
        adapter.notifyDataSetChanged()
    }

    override fun onDestroy() {
        super.onDestroy()
        indexExecutor.shutdownNow()
    }

    private inner class IconGridAdapter : BaseAdapter() {
        private val inflater = LayoutInflater.from(this@IconPickerActivity)

        override fun getCount(): Int = displayedIcons.size
        override fun getItem(position: Int): String = displayedIcons[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: inflater.inflate(R.layout.item_icon_grid, parent, false)
            val holder = (view.tag as? Holder) ?: Holder(view).also { view.tag = it }
            val name = displayedIcons[position]
            holder.tvName.text = IconPackStore.formatDisplayName(name)
            IconPackStore.loadWhiconThumbAsync(holder.ivIcon, assets, name)
            return view
        }
    }

    private class Holder(v: View) {
        val ivIcon: ImageView = v.findViewById(R.id.iv_grid_icon)
        val tvName: TextView = v.findViewById(R.id.tv_grid_name)
    }

    companion object {
        const val EXTRA_SELECTED_ICON = "selected_icon"
        const val EXTRA_INITIAL_QUERY = "initial_query"
    }
}
