package com.example

import android.app.Application
import com.example.di.AppContainer

/**
 * Custom Application class holding the Akshu constructor-injection container.
 * Firebase App Check is intentionally initialized in MainActivity.onCreate() so the
 * launch Intent debug token is always captured.
 */
class AkshuApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
