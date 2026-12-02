package com.thermor.radiator

import android.app.Application
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.CreationExtras

/** Holds the [AppContainer] so every screen shares the same dependencies. */
class RadiatorApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}

/** The app's [AppContainer], for the view model factories. */
fun CreationExtras.appContainer(): AppContainer = (checkNotNull(this[APPLICATION_KEY]) as RadiatorApplication).container
