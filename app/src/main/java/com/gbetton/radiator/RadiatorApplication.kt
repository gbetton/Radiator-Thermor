package com.gbetton.radiator

import android.app.Application
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.CreationExtras
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Holds the [AppContainer] so every screen shares the same dependencies. */
class RadiatorApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        // Android drops the app's alarms when it is force-stopped: set the automatic stops again. In the
        // background, so building the stop's dependencies and reading its preferences never delay the start.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { container.autoStop.rescheduleAll() }
    }
}

/** The app's [AppContainer], for the view model factories. */
fun CreationExtras.appContainer(): AppContainer = (checkNotNull(this[APPLICATION_KEY]) as RadiatorApplication).container
