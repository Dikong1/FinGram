package app.fingram

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fingram.data.AppLanguage
import app.fingram.data.ThemeMode
import app.fingram.data.languageOverride
import app.fingram.ui.FinGramRoot
import app.fingram.ui.FinGramTheme
import app.fingram.ui.MainViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private lateinit var shownLanguage: AppLanguage

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        shownLanguage = (base.applicationContext as FinGramApp).repository.language.value
        applyOverrideConfiguration(base.languageOverride(shownLanguage))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        (application as FinGramApp).repository.takeNamesFrom(resources)
        setContent {
            val language by viewModel.language.collectAsStateWithLifecycle()
            LaunchedEffect(language) { if (language != shownLanguage) recreate() }
            val theme by viewModel.theme.collectAsStateWithLifecycle()
            val dark = when (theme.mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            FinGramTheme(dark, theme.amoled) {
                val background = MaterialTheme.colorScheme.background.toArgb()
                LaunchedEffect(dark, background) {
                    // The status bar icons and window must follow the app's theme, not the phone's.
                    val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                    enableEdgeToEdge(bars, bars)
                    window.decorView.setBackgroundColor(background)
                }
                FinGramRoot(viewModel)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onOpened()
    }
}
