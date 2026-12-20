package com.example.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Handles notification stop action broadcasts for the Akshu foreground service.
 */
class AkshuActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == AkshuAssistantService.ACTION_STOP) {
            AkshuAssistantService.stop(context)
        }
    }
}
