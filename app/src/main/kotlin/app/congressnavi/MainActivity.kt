package app.congressnavi

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.window.OnBackInvokedDispatcher
import android.window.SystemOnBackInvokedCallbacks
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.navigation.AppNavigation
import kotlinx.coroutines.flow.map

class MainActivity : ComponentActivity() {
    /** What another app wants to open, until the map has taken it. */
    private var link: String? by mutableStateOf(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // After a rotation, or from the list of recent apps, the same intent comes again.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) link = intent.link()
        // Android would end an activity that another app started, and with it the navigation.
        if (intent.action != Intent.ACTION_MAIN) keepOnBack()
        val container = (application as AppContainerOwner).container
        setContent {
            val simpleFont by remember { container.data.settings.settings.map { it.simpleFont } }.collectAsStateWithLifecycle(false)
            CongressTheme(simpleFont) { AppNavigation(container, link, onLinkTaken = { link = null }) }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as AppContainerOwner).container.updates.checkIfDue()
    }

    private fun keepOnBack() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            // Android knows this callback and shows the home screen while the finger still moves.
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                SystemOnBackInvokedCallbacks.moveTaskToBackCallback(this),
            )
        } else {
            onBackPressedDispatcher.addCallback(this) { val _ = moveTaskToBack(true) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.link()?.let { link = it }
    }

    private fun Intent.link(): String? = when (action) {
        Intent.ACTION_VIEW -> dataString
        Intent.ACTION_SEND -> getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        else -> null
    }
}
