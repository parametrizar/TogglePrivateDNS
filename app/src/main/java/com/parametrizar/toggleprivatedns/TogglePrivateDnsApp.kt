package com.parametrizar.toggleprivatedns

import android.app.Application
import com.google.android.material.color.DynamicColors

class TogglePrivateDnsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        DynamicColors.applyToActivitiesIfAvailable(this)
    }
}
