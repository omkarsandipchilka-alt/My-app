package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.ui.navigation.AkshuApp
import com.example.ui.viewmodel.AkshuViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModels.
        configureAppCheck(this, intent)

        // STEP 2: Enable full-bleed edge-to-edge rendering.
        enableEdgeToEdge()

        val app = application as AkshuApplication
        val viewModel = ViewModelProvider(
            this,
            AkshuViewModel.factory(app, app.container)
        )[AkshuViewModel::class.java]

        setContent {
            AkshuApp(viewModel = viewModel)
        }
    }
}
