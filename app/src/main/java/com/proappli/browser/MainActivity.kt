package com.proappli.browser

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.ui.BrowserApp
import com.proappli.browser.ui.BrowserTheme

class MainActivity : ComponentActivity() {
    private lateinit var controller: BrowserController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = BrowserController(this)
        controller.openFromIntent(intent)
        setContent {
            BrowserTheme(themeId = controller.settings.theme_id) {
                BrowserApp(controller)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        controller.openFromIntent(intent)
    }

    override fun onPause() {
        super.onPause()
        controller.onPause()
    }

    override fun onResume() {
        super.onResume()
        controller.onResume()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
    }

    override fun onDestroy() {
        if (isFinishing && !isChangingConfigurations) controller.destroy()
        super.onDestroy()
    }
}
