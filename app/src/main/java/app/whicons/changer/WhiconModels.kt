package app.whicons.changer

enum class BgStyle(val id: Int, val label: String) {
    NONE(0, "Transparent"),
    CIRCLE(1, "Circle"),
    SQUIRCLE(2, "Squircle"),
    FROSTED(3, "Frosted");

    companion object {
        fun fromId(id: Int): BgStyle = entries.firstOrNull { it.id == id } ?: NONE
    }
}

enum class IconSize(val id: Int, val label: String, val scale: Float) {
    SMALL(0, "Small", 0.64f),
    NORMAL(1, "Normal", 0.78f),
    LARGE(2, "Large", 0.92f);

    companion object {
        fun fromId(id: Int): IconSize = entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

data class InstalledApp(
    val label: String,
    val packageName: String,
    val className: String,
    val matchedIcon: String?,
    val customIcon: String?
) {
    val activeIcon: String? get() = customIcon ?: matchedIcon
}

data class WidgetConfig(
    val appWidgetId: Int,
    val packageName: String,
    val className: String,
    val iconName: String,
    val label: String,
    val showLabel: Boolean,
    val bgStyle: BgStyle,
    val iconSize: IconSize
)
