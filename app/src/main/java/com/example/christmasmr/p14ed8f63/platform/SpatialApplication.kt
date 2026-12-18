package com.example.christmasmr.p14ed8f63.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.example.christmasmr.p14ed8f63.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
