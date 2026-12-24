package org.fossify.gallery.activities

import android.content.Intent
import android.util.Log
import kotlinx.coroutines.launch
import org.fossify.commons.activities.BaseSplashActivity
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.favoritesDB
import org.fossify.gallery.extensions.getFavoriteFromPath
import org.fossify.gallery.extensions.mediaDB
import org.fossify.gallery.helpers.GalleryDispatchers

class SplashActivity : BaseSplashActivity() {
    override fun initActivity() {
        if (!config.wereFavoritesMigrated) {
            migrateFavorites()
        }

        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    // moves the favorites selected in old versions into their own table, there is no need to wait for it
    @Suppress("TooGenericExceptionCaught")
    private fun migrateFavorites() {
        val appContext = applicationContext
        if (config.appRunCount == 0) {
            config.wereFavoritesMigrated = true
            return
        }

        GalleryDispatchers.appScope.launch(GalleryDispatchers.dbWrite) {
            try {
                val favorites = appContext.mediaDB.getFavorites().map { appContext.getFavoriteFromPath(it.path) }
                appContext.favoritesDB.insertAll(favorites)
                // only set after it was successful, else it is tried again at the next launch
                appContext.config.wereFavoritesMigrated = true
            } catch (e: Exception) {
                Log.e(TAG, "Migrating the favorites failed", e)
            }
        }
    }

    companion object {
        private const val TAG = "SplashActivity"
    }
}
