package com.thermor.radiator

import android.app.Application

/** Holds the [AppContainer] so every screen shares the same dependencies. */
class RadiatorApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
