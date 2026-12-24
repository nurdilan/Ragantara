package id.ragantara

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import id.ragantara.track.Recorder
import id.ragantara.ui.App
import id.ragantara.ui.theme.RagantaraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Recorder.restore(applicationContext)
        val api = Api(applicationContext)
        setContent { RagantaraTheme { App(applicationContext, api) } }
    }
}
