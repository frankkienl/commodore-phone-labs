package nl.frankkie.commodorephonelabs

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
}
