package app.whicons.changer

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

class TrampolineActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra(EXTRA_PKG)
        val cls = intent.getStringExtra(EXTRA_CLS)
        if (!pkg.isNullOrEmpty() && !cls.isNullOrEmpty()) {
            try {
                startActivity(LauncherActions.buildLaunchIntent(this, pkg, cls))
            } catch (_: Exception) {
                Toast.makeText(this, "App not installed", Toast.LENGTH_SHORT).show()
            }
        }
        finish()
    }

    companion object {
        const val EXTRA_PKG = "pkg"
        const val EXTRA_CLS = "cls"
    }
}
