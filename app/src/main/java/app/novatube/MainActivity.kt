package app.novatube

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.novatube.remote.RemoteBus
import app.novatube.ui.NovaRoot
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
