package com.example.abhijeet.bloodbank

import android.app.Application
import android.content.Context
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.DataManager
import org.osmdroid.config.Configuration
import java.io.File

class BloodBankApp : Application() {

    override fun onCreate() {
        super.onCreate()

        // Enterprise Crash & Diagnostics Vault
        com.example.abhijeet.bloodbank.data.diagnostics.DiagnosticsTracker.install(this)

        val dataManager = DataManager.getInstance(this)
        val apiRepo = ApiRepository.getInstance()
        apiRepo.tokenProvider = { dataManager.authToken }
        apiRepo.dataManager = dataManager
        apiRepo.initPersistentCache(dataManager)

        // OSMDroid configuration with compliant User-Agent & dedicated internal app cache
        val ctx: Context = applicationContext
        val prefs = ctx.getSharedPreferences("${ctx.packageName}_preferences", Context.MODE_PRIVATE)
        Configuration.getInstance().load(ctx, prefs)
        Configuration.getInstance().userAgentValue = "LifeShare-EmergencyDonorTracking/2.1 (contact: abhijeet.pradhan226@gmail.com; android)"

        val osmBasePath = File(ctx.cacheDir, "osmdroid")
        val osmTilesPath = File(osmBasePath, "tiles")
        if (!osmTilesPath.exists()) osmTilesPath.mkdirs()
        Configuration.getInstance().osmdroidBasePath = osmBasePath
        Configuration.getInstance().osmdroidTileCache = osmTilesPath
    }
}
