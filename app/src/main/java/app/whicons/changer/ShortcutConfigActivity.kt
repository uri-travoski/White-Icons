package app.whicons.changer

import android.app.Activity
import android.content.Intent
import android.os.Bundle

class ShortcutConfigActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val i = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_SHORTCUT_MODE, true)
        }
        startActivityForResult(i, REQ_SHORTCUT)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        setResult(resultCode, data)
        finish()
    }

    companion object {
        private const val REQ_SHORTCUT = 401
    }
}
