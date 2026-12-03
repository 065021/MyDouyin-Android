package dev.margbug.mydouyin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.SettingsStore
import dev.margbug.mydouyin.ui.screens.MainShell
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val repo by lazy { CoreRepository() }
    private val settingsStore by lazy { SettingsStore(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        lifecycleScope.launch {
            CoreManager.ensureStarted(applicationContext)
        }

        setContent {
            MainShell(
                repo = repo,
                settingsStore = settingsStore
            )
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            CoreManager.shutdown()
        }
        super.onDestroy()
    }
}
