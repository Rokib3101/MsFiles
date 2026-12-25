package com.rokib3101.msfiles

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.rokib3101.msfiles.data.Device
import com.rokib3101.msfiles.ui.MsFilesRoot

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) receive(intent)
        setContent { MsFilesRoot(model) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    override fun onResume() {
        super.onResume()
        // The user may have changed the permission in system settings.
        model.refreshAccess()
        model.operations.changed()
    }

    override fun onStop() {
        super.onStop()
        // Lock as soon as the app is no longer on screen.
        if (!isChangingConfigurations) model.lockVault()
    }

    private fun receive(intent: Intent) {
        val uris = Device.sharedUris(intent)
        if (uris.isNotEmpty()) {
            model.shared = uris
            model.lockVault()
            model.pages.clear()
            model.tab = Tab.BROWSE
        }
    }
}
