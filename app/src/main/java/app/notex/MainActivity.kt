package app.notex

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.notex.ui.NoteXApp
import app.notex.ui.NoteXTheme

class MainActivity : ComponentActivity() {
    private val model: NoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val theme by model.themeMode.collectAsState()
            NoteXTheme(theme) {
                NoteXApp(model)
            }
        }
    }
}
