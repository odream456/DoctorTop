package com.doktortop.app

import android.app.Application
import com.doktortop.app.data.AppPrefs
import com.doktortop.app.data.GeoCatalogStore
import com.doktortop.app.util.UserLocation
import org.osmdroid.config.Configuration
import java.io.File

class DoktorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppPrefs.applySaved(this)
        UserLocation.loadSavedLocation(this)
        GeoCatalogStore.refreshAsync(this) { UserLocation.loadSavedLocation(this) }

        val conf = Configuration.getInstance()
        conf.userAgentValue = packageName
        conf.osmdroidBasePath = File(cacheDir, "osmdroid")
        conf.osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
    }
}
