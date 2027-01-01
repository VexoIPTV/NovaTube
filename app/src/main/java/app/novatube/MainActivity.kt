package app.novatube

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.novatube.data.StartGuard
import app.novatube.remote.RemoteBus
import app.novatube.ui.JankMeter
import app.novatube.ui.NovaRoot
import app.novatube.ui.PipState
import app.novatube.ui.NovaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) takeLink(intent)
        setContent {
            NovaTheme {
                NovaRoot()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Ruckel-Messung läuft nur, solange die App im Vordergrund ist.
        JankMeter.start()
    }

    override fun onPause() {
        JankMeter.stop()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        // Normal in den Hintergrund gegangen: der Start war kein Absturz.
        StartGuard.markStable()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PipState.active = isInPictureInPictureMode
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeLink(intent)
    }

    /** Öffnet ein Video, wenn die App über einen Link (vexotube://watch?v=…) gestartet wurde. */
    private fun takeLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "vexotube") return
        val id = data.getQueryParameter("v") ?: return
        if (Regex("^[A-Za-z0-9_-]{11}$").matches(id)) RemoteBus.pendingOpen = id
    }
}
