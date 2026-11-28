package app.whicons.changer

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.ProgressBar
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

object AppUpdater {
    private const val RELEASES_API =
        "https://api.github.com/repos/uri-travoski/White-icons-changer-android/releases/latest"
    const val ACTION_INSTALL_STATUS = "app.whicons.changer.ACTION_INSTALL_STATUS"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val netExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "whicon-updater").apply { isDaemon = true }
    }

    data class ReleaseInfo(
        val tagName: String,
        val notes: String,
        val apkUrl: String,
        val apkSizeBytes: Long
    )

    fun getCurrentVersionName(context: Context): String {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }
    }

    fun checkForUpdate(
        activity: Activity,
        onCheckingChanged: (Boolean) -> Unit
    ) {
        onCheckingChanged(true)
        val currentVer = getCurrentVersionName(activity)

        netExecutor.execute {
            val result = try {
                fetchLatestRelease(currentVer)
            } catch (e: Exception) {
                Result.failure(e)
            }

            mainHandler.post {
                onCheckingChanged(false)
                if (activity.isFinishing || activity.isDestroyed) return@post

                result.onFailure { err ->
                    Toast.makeText(
                        activity,
                        "Update check failed: ${err.message ?: "Network error"}",
                        Toast.LENGTH_LONG
                    ).show()
                }.onSuccess { release ->
                    if (release == null) {
                        Toast.makeText(
                            activity,
                            "No APK release found on GitHub",
                            Toast.LENGTH_SHORT
                        ).show()
                        return@onSuccess
                    }
                    if (isNewerVersion(release.tagName, currentVer)) {
                        showUpdateDialog(activity, currentVer, release)
                    } else {
                        AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle("Up to Date")
                            .setMessage("You are running the latest version (v$currentVer).")
                            .setPositiveButton("OK", null)
                            .show()
                    }
                }
            }
        }
    }

    fun handleInstallIntent(activity: Activity, intent: Intent) {
        if (intent.action != ACTION_INSTALL_STATUS) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmIntent = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    activity.startActivity(confirmIntent)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Toast.makeText(activity, "App updated!", Toast.LENGTH_SHORT).show()
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Install failed"
                Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showUpdateDialog(activity: Activity, currentVer: String, release: ReleaseInfo) {
        val sizeMb = if (release.apkSizeBytes > 0) {
            String.format("%.1f MB", release.apkSizeBytes / (1024.0 * 1024.0))
        } else {
            "APK"
        }
        val notesPart = release.notes.trim().takeIf { it.isNotEmpty() }?.let { "\n\n$it" } ?: ""
        AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Update Available: ${release.tagName}")
            .setMessage("Current: v$currentVer\nNew: ${release.tagName} ($sizeMb)$notesPart")
            .setNegativeButton("Later", null)
            .setPositiveButton("Update Now") { _, _ ->
                if (!activity.packageManager.canRequestPackageInstalls()) {
                    promptInstallPermission(activity)
                } else {
                    downloadAndInstall(activity, release)
                }
            }
            .show()
    }

    private fun promptInstallPermission(activity: Activity) {
        AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Allow App Installs")
            .setMessage("Enable \"Install unknown apps\" for Whicons Changer, then tap Update again.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Open Settings") { _, _ ->
                val i = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${activity.packageName}")
                )
                activity.startActivity(i)
            }
            .show()
    }

    private fun downloadAndInstall(activity: Activity, release: ReleaseInfo) {
        val pad = UiHelpers.dp(activity.window.decorView, 20)
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad / 2)
        }
        val statusText = TextView(activity).apply {
            text = "Downloading ${release.tagName}..."
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 14f
        }
        val progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = release.apkSizeBytes <= 0
            max = 100
            setPadding(0, pad / 2, 0, 0)
        }
        container.addView(statusText)
        container.addView(progressBar)

        val cancelled = AtomicBoolean(false)
        val dialog = AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Updating Whicons Changer")
            .setView(container)
            .setCancelable(false)
            .setNegativeButton("Cancel") { _, _ -> cancelled.set(true) }
            .show()

        netExecutor.execute {
            var session: PackageInstaller.Session? = null
            var conn: HttpURLConnection? = null
            try {
                conn = openFollowingRedirects(release.apkUrl, accept = "application/octet-stream")
                val totalBytes = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes

                val installer = activity.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                if (totalBytes > 0) params.setSize(totalBytes)
                val sessionId = installer.createSession(params)
                session = installer.openSession(sessionId)

                session.openWrite("base.apk", 0, totalBytes.coerceAtLeast(-1L)).use { out ->
                    BufferedInputStream(conn.inputStream, 32 * 1024).use { input ->
                        val buf = ByteArray(16 * 1024)
                        var copied = 0L
                        var lastPct = -1
                        while (true) {
                            if (cancelled.get()) {
                                throw InterruptedException("Cancelled")
                            }
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            copied += read
                            if (totalBytes > 0) {
                                val pct = ((copied * 100) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    mainHandler.post {
                                        if (!cancelled.get() && dialog.isShowing) {
                                            progressBar.isIndeterminate = false
                                            progressBar.progress = pct
                                            statusText.text = String.format(
                                                "Downloading... %d%% (%.1f / %.1f MB)",
                                                pct,
                                                copied / 1048576.0,
                                                totalBytes / 1048576.0
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    session.fsync(out)
                }

                if (cancelled.get()) {
                    session.abandon()
                    return@execute
                }

                val callbackIntent = Intent(activity, MainActivity::class.java).apply {
                    action = ACTION_INSTALL_STATUS
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                val piFlags = if (Build.VERSION.SDK_INT >= 31) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getActivity(activity, sessionId, callbackIntent, piFlags)

                mainHandler.post {
                    if (dialog.isShowing) dialog.dismiss()
                }
                session.commit(pendingIntent.intentSender)
                session = null
            } catch (e: Exception) {
                try {
                    session?.abandon()
                } catch (_: Exception) {
                }
                mainHandler.post {
                    if (dialog.isShowing) dialog.dismiss()
                    if (!cancelled.get() && !activity.isFinishing) {
                        Toast.makeText(
                            activity,
                            "Update failed: ${e.message ?: "Download error"}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } finally {
                conn?.disconnect()
            }
        }
    }

    private fun fetchLatestRelease(currentVer: String): Result<ReleaseInfo?> {
        val conn = openFollowingRedirects(
            RELEASES_API,
            accept = "application/vnd.github+json",
            userAgent = "WhiconsChanger/$currentVer"
        )
        return try {
            val code = conn.responseCode
            val stream: InputStream? = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                return Result.failure(RuntimeException("GitHub API HTTP $code"))
            }

            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").trim()
            val notes = json.optString("body", "").trim()
            val assets = json.optJSONArray("assets")
            var apkUrl = ""
            var apkSize = 0L
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name", "")
                    val url = a.optString("browser_download_url", "")
                    if (name.endsWith(".apk", ignoreCase = true) && url.isNotEmpty()) {
                        apkUrl = url
                        apkSize = a.optLong("size", 0L)
                        break
                    }
                }
            }
            if (tag.isEmpty() || apkUrl.isEmpty()) {
                Result.success(null)
            } else {
                Result.success(ReleaseInfo(tag, notes, apkUrl, apkSize))
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun openFollowingRedirects(
        startUrl: String,
        accept: String,
        userAgent: String = "WhiconsChanger"
    ): HttpURLConnection {
        var currentUrl = startUrl
        for (hop in 0 until 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 20_000
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", userAgent)
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrEmpty()) throw RuntimeException("Redirect missing Location")
                currentUrl = URL(URL(currentUrl), loc).toString()
                continue
            }
            return conn
        }
        throw RuntimeException("Too many redirects")
    }

    internal fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val remoteParts = parseVersionParts(remoteTag)
        val currentParts = parseVersionParts(currentVersion)
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        if (cleaned.isEmpty()) return listOf(0)
        return cleaned.split('.').map { seg ->
            seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }
    }
}
