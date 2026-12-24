package org.fossify.gallery

import android.content.ComponentCallbacks2
import com.bumptech.glide.Glide
import com.github.ajalt.reprint.core.Reprint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.fossify.commons.FossifyApp
import org.fossify.gallery.helpers.DeviceTierProfile
import org.fossify.gallery.helpers.GalleryDispatchers

class App : FossifyApp() {

    override val isAppLockFeatureAvailable = true

    override fun onCreate() {
        super.onCreate()
        DeviceTierProfile.init(this)
        GalleryDispatchers.appScope.launch(Dispatchers.Default) {
            Reprint.initialize(this@App)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!Glide.isInitialized()) {
            return
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        ) {
            val glide = Glide.get(this)
            glide.trimMemory(level)
            if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
                glide.clearMemory()
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (!Glide.isInitialized()) {
            return
        }
        Glide.get(this).clearMemory()
    }
}
