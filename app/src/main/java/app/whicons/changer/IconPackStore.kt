package app.whicons.changer

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

object IconPackStore {
    private val mainHandler = Handler(Looper.getMainLooper())

    private val decodeExecutor: ExecutorService = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "whicon-decode").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY + 1
        }
    }

    // 3 MB bounded cache for 72x72 Whicons grid thumbnails
    private val whiconThumbCache = object : LruCache<String, Bitmap>(3 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    // 2 MB bounded cache for downscaled installed app launcher icons
    private val appIconCache = object : LruCache<String, Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    @Volatile
    private var cachedAllIcons: List<String>? = null

    @Volatile
    private var cachedLatestIcons: List<String>? = null

    fun clearMemoryCaches() {
        whiconThumbCache.evictAll()
        appIconCache.evictAll()
    }

    fun getAllIconNames(assets: AssetManager): List<String> {
        cachedAllIcons?.let { return it }
        synchronized(this) {
            cachedAllIcons?.let { return it }
            val list = ArrayList<String>(8100)
            BufferedReader(InputStreamReader(assets.open("icons.txt"), Charsets.UTF_8), 16 * 1024).use { br ->
                var line: String?
                while (br.readLine().also { line = it } != null) {
                    val s = line!!.trim()
                    if (s.isNotEmpty()) list.add(s)
                }
            }
            cachedAllIcons = list
            return list
        }
    }

    fun getLatestIconNames(assets: AssetManager): List<String> {
        cachedLatestIcons?.let { return it }
        synchronized(this) {
            cachedLatestIcons?.let { return it }
            val list = ArrayList<String>(128)
            BufferedReader(InputStreamReader(assets.open("latest.txt"), Charsets.UTF_8), 4096).use { br ->
                var line: String?
                while (br.readLine().also { line = it } != null) {
                    val s = line!!.trim()
                    if (s.isNotEmpty()) list.add(s)
                }
            }
            cachedLatestIcons = list
            return list
        }
    }

    /**
     * Streams appfilter.tsv once, storing matches ONLY for packages installed on this device.
     * Returns Pair(exactComponentMap["pkg/cls" -> icon], packageFallbackMap["pkg" -> icon]).
     */
    fun matchInstalledApps(
        assets: AssetManager,
        installedPackages: Set<String>
    ): Pair<HashMap<String, String>, HashMap<String, String>> {
        val exactMap = HashMap<String, String>(installedPackages.size * 2)
        val pkgMap = HashMap<String, String>(installedPackages.size)
        if (installedPackages.isEmpty()) return exactMap to pkgMap

        BufferedReader(InputStreamReader(assets.open("appfilter.tsv"), Charsets.UTF_8), 32 * 1024).use { br ->
            var line: String?
            while (br.readLine().also { line = it } != null) {
                val row = line!!
                val t1 = row.indexOf('\t')
                if (t1 <= 0) continue
                val pkg = row.substring(0, t1)
                if (!installedPackages.contains(pkg)) continue
                val t2 = row.indexOf('\t', t1 + 1)
                if (t2 <= t1 + 1) continue
                val cls = row.substring(t1 + 1, t2)
                val icon = row.substring(t2 + 1)
                exactMap["$pkg/$cls"] = icon
                if (!pkgMap.containsKey(pkg)) {
                    pkgMap[pkg] = icon
                }
            }
        }
        return exactMap to pkgMap
    }

    fun decodeThumbnail(assets: AssetManager, iconName: String): Bitmap? {
        whiconThumbCache.get(iconName)?.let { return it }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = 2 // 144x144 -> 72x72 (~20 KB per bitmap)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = try {
            assets.open("icons/$iconName.png").use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (_: Exception) {
            null
        }
        if (bmp != null) {
            whiconThumbCache.put(iconName, bmp)
        }
        return bmp
    }

    fun decodeFullIcon(assets: AssetManager, iconName: String): Bitmap? {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return try {
            assets.open("icons/$iconName.png").use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (_: Exception) {
            null
        }
    }

    fun loadWhiconThumbAsync(imageView: ImageView, assets: AssetManager, iconName: String?) {
        imageView.tag = iconName
        if (iconName.isNullOrEmpty()) {
            imageView.setImageDrawable(null)
            return
        }
        whiconThumbCache.get(iconName)?.let {
            imageView.setImageBitmap(it)
            return
        }
        imageView.setImageDrawable(null)
        decodeExecutor.execute {
            if (imageView.tag != iconName) return@execute
            val bmp = decodeThumbnail(assets, iconName) ?: return@execute
            mainHandler.post {
                if (imageView.tag == iconName) {
                    imageView.setImageBitmap(bmp)
                }
            }
        }
    }

    fun loadAppIconAsync(imageView: ImageView, pm: PackageManager, pkg: String, cls: String) {
        val key = "$pkg/$cls"
        imageView.tag = key
        appIconCache.get(key)?.let {
            imageView.setImageBitmap(it)
            return
        }
        imageView.setImageDrawable(null)
        decodeExecutor.execute {
            if (imageView.tag != key) return@execute
            val bmp = try {
                val cmp = android.content.ComponentName(pkg, cls)
                val drawable = try {
                    pm.getActivityIcon(cmp)
                } catch (_: Exception) {
                    pm.getApplicationIcon(pkg)
                }
                drawableToSmallBitmap(drawable, 96)
            } catch (_: Exception) {
                null
            } ?: return@execute
            appIconCache.put(key, bmp)
            mainHandler.post {
                if (imageView.tag == key) {
                    imageView.setImageBitmap(bmp)
                }
            }
        }
    }

    private fun drawableToSmallBitmap(drawable: Drawable, maxPx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val src = drawable.bitmap
            if (src.width <= maxPx && src.height <= maxPx) return src
            return Bitmap.createScaledBitmap(src, maxPx, maxPx, true)
        }
        val out = Bitmap.createBitmap(maxPx, maxPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        drawable.setBounds(0, 0, maxPx, maxPx)
        drawable.draw(canvas)
        return out
    }

    fun renderCompositeIcon(
        context: Context,
        iconName: String,
        bgStyle: BgStyle,
        iconSize: IconSize,
        outputPx: Int = 192,
        forceDarkPlateForAdaptive: Boolean = false
    ): Bitmap? {
        val raw = decodeFullIcon(context.assets, iconName) ?: return null
        val out = Bitmap.createBitmap(outputPx, outputPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val effectiveBg = if (forceDarkPlateForAdaptive && bgStyle == BgStyle.NONE) {
            BgStyle.SQUIRCLE
        } else {
            bgStyle
        }

        if (forceDarkPlateForAdaptive) {
            // Adaptive icon canvas: fill 100% with dark plate; launcher crops safe zone.
            paint.color = when (effectiveBg) {
                BgStyle.FROSTED -> 0xFF1F2430.toInt()
                else -> 0xFF13151C.toInt()
            }
            canvas.drawRect(0f, 0f, outputPx.toFloat(), outputPx.toFloat(), paint)
        } else {
            when (effectiveBg) {
                BgStyle.NONE -> Unit
                BgStyle.CIRCLE -> {
                    paint.color = 0xEB12141C.toInt()
                    val r = outputPx * 0.46f
                    canvas.drawCircle(outputPx / 2f, outputPx / 2f, r, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = outputPx * 0.015f
                    paint.color = 0x66FFFFFF
                    canvas.drawCircle(outputPx / 2f, outputPx / 2f, r - paint.strokeWidth / 2f, paint)
                    paint.style = Paint.Style.FILL
                }
                BgStyle.SQUIRCLE -> {
                    paint.color = 0xEB12141C.toInt()
                    val pad = outputPx * 0.05f
                    val rect = RectF(pad, pad, outputPx - pad, outputPx - pad)
                    val radius = outputPx * 0.24f
                    canvas.drawRoundRect(rect, radius, radius, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = outputPx * 0.015f
                    paint.color = 0x55FFFFFF
                    canvas.drawRoundRect(rect, radius, radius, paint)
                    paint.style = Paint.Style.FILL
                }
                BgStyle.FROSTED -> {
                    paint.color = 0xA612141C.toInt()
                    val pad = outputPx * 0.05f
                    val rect = RectF(pad, pad, outputPx - pad, outputPx - pad)
                    val radius = outputPx * 0.24f
                    canvas.drawRoundRect(rect, radius, radius, paint)
                }
            }
        }

        // For adaptive bitmaps, Android recommends icon content stay within ~62% center safe zone.
        val scale = if (forceDarkPlateForAdaptive) {
            iconSize.scale * 0.68f
        } else if (effectiveBg != BgStyle.NONE) {
            iconSize.scale * 0.78f
        } else {
            iconSize.scale
        }

        val drawSize = outputPx * scale
        val offset = (outputPx - drawSize) / 2f
        val dst = RectF(offset, offset, offset + drawSize, offset + drawSize)
        paint.reset()
        paint.isAntiAlias = true
        paint.isFilterBitmap = true
        canvas.drawBitmap(raw, null, dst, paint)
        raw.recycle()
        return out
    }

    fun formatDisplayName(iconName: String): String =
        iconName.replace('_', ' ').trim()
}
