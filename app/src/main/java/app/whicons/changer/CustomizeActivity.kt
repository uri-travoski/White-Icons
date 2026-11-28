package app.whicons.changer

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class CustomizeActivity : Activity() {

    private lateinit var pkg: String
    private lateinit var cls: String
    private var matchedIcon: String? = null
    private var selectedIcon: String? = null
    private var customLabel: String = ""
    private var showLabel: Boolean = true
    private var bgStyle: BgStyle = BgStyle.NONE
    private var iconSize: IconSize = IconSize.NORMAL

    private var editWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var shortcutResultMode = false
    private var previewDarkBg = true

    private lateinit var previewStage: LinearLayout
    private lateinit var ivPreview: ImageView
    private lateinit var tvPreviewLabel: TextView
    private lateinit var tvIconName: TextView
    private lateinit var btnResetMatch: Button
    private lateinit var cbShowLabel: CheckBox

    private var previewBitmap: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_customize)
        UiHelpers.setupDarkChrome(this, findViewById(R.id.root_customize))

        editWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        shortcutResultMode = intent.getBooleanExtra(MainActivity.EXTRA_SHORTCUT_MODE, false)

        val existingWidget = if (editWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            PrefsStore.getWidget(this, editWidgetId)
        } else {
            null
        }

        pkg = existingWidget?.packageName ?: intent.getStringExtra(EXTRA_PKG) ?: ""
        cls = existingWidget?.className ?: intent.getStringExtra(EXTRA_CLS) ?: ""
        matchedIcon = intent.getStringExtra(EXTRA_MATCHED_ICON)
        selectedIcon = existingWidget?.iconName
            ?: intent.getStringExtra(EXTRA_ICON)
            ?: matchedIcon
            ?: PrefsStore.getAppIconOverride(this, pkg, cls)
        customLabel = existingWidget?.label ?: intent.getStringExtra(EXTRA_LABEL) ?: pkg
        showLabel = existingWidget?.showLabel ?: PrefsStore.getDefaultShowLabel(this)
        bgStyle = existingWidget?.bgStyle ?: PrefsStore.getDefaultBg(this)
        iconSize = existingWidget?.iconSize ?: PrefsStore.getDefaultSize(this)

        if (pkg.isEmpty() || cls.isEmpty()) {
            finish()
            return
        }

        findViewById<TextView>(R.id.tv_target_pkg).text = pkg
        findViewById<Button>(R.id.btn_back).setOnClickListener { finish() }

        previewStage = findViewById(R.id.preview_stage)
        ivPreview = findViewById(R.id.iv_preview_icon)
        tvPreviewLabel = findViewById(R.id.tv_preview_label)
        tvIconName = findViewById(R.id.tv_selected_icon_name)
        btnResetMatch = findViewById(R.id.btn_reset_match)
        cbShowLabel = findViewById(R.id.cb_show_label)

        val btnToggleWall = findViewById<Button>(R.id.btn_toggle_wallpaper)
        btnToggleWall.setOnClickListener {
            previewDarkBg = !previewDarkBg
            updatePreviewWallpaper(btnToggleWall)
        }
        updatePreviewWallpaper(btnToggleWall)

        findViewById<Button>(R.id.btn_pick_icon).setOnClickListener {
            val i = Intent(this, IconPickerActivity::class.java).apply {
                putExtra(IconPickerActivity.EXTRA_INITIAL_QUERY, customLabel.split(' ').firstOrNull() ?: "")
            }
            startActivityForResult(i, REQ_PICK_ICON)
        }

        btnResetMatch.setOnClickListener {
            selectedIcon = matchedIcon
            refreshPreview()
        }

        val etLabel = findViewById<EditText>(R.id.et_custom_label)
        etLabel.setText(customLabel)
        etLabel.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                customLabel = s?.toString() ?: ""
                refreshPreviewLabel()
            }
        })

        cbShowLabel.isChecked = showLabel
        cbShowLabel.setOnCheckedChangeListener { _, isChecked ->
            showLabel = isChecked
            refreshPreviewLabel()
        }

        setupBgButtons()
        setupSizeButtons()
        setupActionButtons()
        refreshPreview()

        // If no icon was matched automatically, let the user pick one immediately
        if (selectedIcon == null) {
            val i = Intent(this, IconPickerActivity::class.java).apply {
                putExtra(IconPickerActivity.EXTRA_INITIAL_QUERY, customLabel.split(' ').firstOrNull() ?: "")
            }
            startActivityForResult(i, REQ_PICK_ICON)
        }
    }

    private fun updatePreviewWallpaper(btn: Button) {
        if (previewDarkBg) {
            previewStage.setBackgroundResource(R.drawable.bg_preview_dark)
            tvPreviewLabel.setTextColor(0xFFFFFFFF.toInt())
            btn.text = "Light BG"
        } else {
            previewStage.setBackgroundResource(R.drawable.bg_preview_light)
            tvPreviewLabel.setTextColor(0xFF14161D.toInt())
            btn.text = "Dark BG"
        }
    }

    private fun setupBgButtons() {
        val map = listOf(
            R.id.bg_none to BgStyle.NONE,
            R.id.bg_circle to BgStyle.CIRCLE,
            R.id.bg_squircle to BgStyle.SQUIRCLE,
            R.id.bg_frosted to BgStyle.FROSTED
        )
        fun update() {
            for ((id, style) in map) {
                val tv = findViewById<TextView>(id)
                val sel = bgStyle == style
                tv.setBackgroundResource(if (sel) R.drawable.bg_chip_selected else R.drawable.bg_chip)
                tv.setTextColor(if (sel) 0xFFFFFFFF.toInt() else 0xFF949BB0.toInt())
            }
        }
        for ((id, style) in map) {
            findViewById<TextView>(id).setOnClickListener {
                bgStyle = style
                update()
                refreshPreview()
            }
        }
        update()
    }

    private fun setupSizeButtons() {
        val map = listOf(
            R.id.size_small to IconSize.SMALL,
            R.id.size_normal to IconSize.NORMAL,
            R.id.size_large to IconSize.LARGE
        )
        fun update() {
            for ((id, sz) in map) {
                val tv = findViewById<TextView>(id)
                val sel = iconSize == sz
                tv.setBackgroundResource(if (sel) R.drawable.bg_chip_selected else R.drawable.bg_chip)
                tv.setTextColor(if (sel) 0xFFFFFFFF.toInt() else 0xFF949BB0.toInt())
            }
        }
        for ((id, sz) in map) {
            findViewById<TextView>(id).setOnClickListener {
                iconSize = sz
                update()
                refreshPreview()
            }
        }
        update()
    }

    private fun setupActionButtons() {
        val btnWidget = findViewById<Button>(R.id.btn_add_widget)
        val btnShortcut = findViewById<Button>(R.id.btn_add_shortcut)
        val tvNote = findViewById<TextView>(R.id.tv_method_note)

        when {
            editWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID -> {
                btnWidget.text = "Save 1×1 Widget"
                btnShortcut.visibility = View.GONE
                cbShowLabel.visibility = View.VISIBLE
                tvNote.text = "Updates this 1×1 widget directly on your home screen."
                btnWidget.setOnClickListener { saveExistingWidget() }
            }
            shortcutResultMode -> {
                btnWidget.text = "Use This Icon for Shortcut"
                btnShortcut.visibility = View.GONE
                cbShowLabel.visibility = View.GONE
                tvNote.text = "Returns this Whicons shortcut directly to your launcher."
                btnWidget.setOnClickListener { returnLauncherShortcut() }
            }
            else -> {
                btnWidget.setOnClickListener { pinWidget() }
                btnShortcut.setOnClickListener { pinShortcut() }
            }
        }
    }

    private fun refreshPreview() {
        val iconName = selectedIcon
        if (iconName == null) {
            tvIconName.text = "No icon selected"
            ivPreview.setImageResource(R.drawable.ic_whicons_mark)
            btnResetMatch.visibility = View.GONE
        } else {
            tvIconName.text = IconPackStore.formatDisplayName(iconName)
            btnResetMatch.visibility =
                if (matchedIcon != null && matchedIcon != iconName) View.VISIBLE else View.GONE
            val bmp = IconPackStore.renderCompositeIcon(
                context = this,
                iconName = iconName,
                bgStyle = bgStyle,
                iconSize = iconSize,
                outputPx = 192,
                forceDarkPlateForAdaptive = false
            )
            previewBitmap?.recycle()
            previewBitmap = bmp
            if (bmp != null) {
                ivPreview.setImageBitmap(bmp)
            }
        }
        refreshPreviewLabel()
    }

    private fun refreshPreviewLabel() {
        if (showLabel && customLabel.isNotBlank()) {
            tvPreviewLabel.visibility = View.VISIBLE
            tvPreviewLabel.text = customLabel
        } else {
            tvPreviewLabel.visibility = View.GONE
        }
    }

    private fun ensureIconSelected(): String? {
        val icon = selectedIcon
        if (icon.isNullOrEmpty()) {
            Toast.makeText(this, "Pick a Whicons icon first", Toast.LENGTH_SHORT).show()
            return null
        }
        return icon
    }

    private fun saveExistingWidget() {
        val icon = ensureIconSelected() ?: return
        val cfg = WidgetConfig(
            appWidgetId = editWidgetId,
            packageName = pkg,
            className = cls,
            iconName = icon,
            label = customLabel.trim(),
            showLabel = showLabel,
            bgStyle = bgStyle,
            iconSize = iconSize
        )
        PrefsStore.saveWidget(this, cfg)
        PrefsStore.saveStyleDefaults(this, bgStyle, iconSize, showLabel)
        PrefsStore.saveAppIconOverride(this, pkg, cls, icon)
        WhiconWidgetProvider.updateWidget(this, AppWidgetManager.getInstance(this), editWidgetId)

        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, editWidgetId)
        setResult(RESULT_OK, result)
        Toast.makeText(this, "Widget updated", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun pinWidget() {
        val icon = ensureIconSelected() ?: return
        val cfg = WidgetConfig(
            appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID,
            packageName = pkg,
            className = cls,
            iconName = icon,
            label = customLabel.trim(),
            showLabel = showLabel,
            bgStyle = bgStyle,
            iconSize = iconSize
        )
        val ok = LauncherActions.requestPinWidget(this, cfg)
        if (!ok) {
            Toast.makeText(
                this,
                "Launcher doesn't support 1-tap widget pinning. Add 'Whicon 1×1' from your home screen widgets instead.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun pinShortcut() {
        val icon = ensureIconSelected() ?: return
        val ok = LauncherActions.requestPinShortcut(
            context = this,
            packageName = pkg,
            className = cls,
            label = customLabel.trim(),
            iconName = icon,
            bgStyle = bgStyle,
            iconSize = iconSize
        )
        if (!ok) {
            Toast.makeText(
                this,
                "Launcher doesn't support shortcut pinning. Use the 1×1 Widget button instead.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    @Suppress("DEPRECATION")
    private fun returnLauncherShortcut() {
        val icon = ensureIconSelected() ?: return
        val bmp = IconPackStore.renderCompositeIcon(
            context = this,
            iconName = icon,
            bgStyle = if (bgStyle == BgStyle.NONE) BgStyle.SQUIRCLE else bgStyle,
            iconSize = iconSize,
            outputPx = 192,
            forceDarkPlateForAdaptive = false
        ) ?: return
        PrefsStore.saveAppIconOverride(this, pkg, cls, icon)
        val launchIntent = LauncherActions.buildLaunchIntent(this, pkg, cls)
        val res = Intent().apply {
            putExtra(Intent.EXTRA_SHORTCUT_INTENT, launchIntent)
            putExtra(Intent.EXTRA_SHORTCUT_NAME, customLabel.trim().ifEmpty { pkg })
            putExtra(Intent.EXTRA_SHORTCUT_ICON, bmp)
        }
        setResult(RESULT_OK, res)
        finish()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_ICON && resultCode == RESULT_OK) {
            val picked = data?.getStringExtra(IconPickerActivity.EXTRA_SELECTED_ICON)
            if (!picked.isNullOrEmpty()) {
                selectedIcon = picked
                refreshPreview()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        previewBitmap?.recycle()
        previewBitmap = null
    }

    companion object {
        const val EXTRA_PKG = "extra_pkg"
        const val EXTRA_CLS = "extra_cls"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_MATCHED_ICON = "extra_matched_icon"
        const val EXTRA_ICON = "extra_icon"
        private const val REQ_PICK_ICON = 201
    }
}
