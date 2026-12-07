package com.olibrauma.dipteracore

import android.app.Application
import com.olibrauma.dipteracore.engine.Diptera

class DipteraApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Diptera.init(this, CoreEdition())
    }
}
