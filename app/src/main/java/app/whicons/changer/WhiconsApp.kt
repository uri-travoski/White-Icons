package app.whicons.changer

import android.app.Application
import android.content.ComponentCallbacks2

class WhiconsApp : Application() {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            IconPackStore.clearMemoryCaches()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        IconPackStore.clearMemoryCaches()
    }
}
