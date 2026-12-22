package nl.frankkie.commodorephonelabs

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import nl.frankkie.commodorephonelabs.browser.BrowserController
import nl.frankkie.commodorephonelabs.browser.BrowserScreen
import nl.frankkie.commodorephonelabs.ui.theme.CommodorePhoneLabsTheme

class BrowserActivity : ComponentActivity() {

    private lateinit var browserController: BrowserController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        browserController = BrowserController(this)
        handleIncomingIntent(intent)

        setContent {
            CommodorePhoneLabsTheme {
                BrowserScreen(
                    controller = browserController,
                    onToggleImmersive = { immersive ->
                        setImmersiveMode(immersive)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val initialUrl = intent?.getStringExtra(EXTRA_INITIAL_URL)?.takeIf { it.isNotBlank() }
        if (initialUrl != null && ::browserController.isInitialized) {
            browserController.openUrl(initialUrl)
        }
    }

    private fun setImmersiveMode(enabled: Boolean) {
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        if (enabled) {
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onResume() {
        super.onResume()
        if (::browserController.isInitialized) {
            browserController.onResume()
        }
    }

    override fun onPause() {
        if (::browserController.isInitialized) {
            browserController.onPause()
        }
        super.onPause()
    }

    override fun onDestroy() {
        if (::browserController.isInitialized) {
            browserController.destroy()
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_INITIAL_URL = "extra_initial_url"

        fun createIntent(context: Context, url: String): Intent {
            return Intent(context, BrowserActivity::class.java).apply {
                putExtra(EXTRA_INITIAL_URL, url)
            }
        }
    }
}
