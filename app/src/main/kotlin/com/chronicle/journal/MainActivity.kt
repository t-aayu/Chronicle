package com.chronicle.journal

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chronicle.journal.core.common.ChronicleApplication
import com.chronicle.journal.core.share.IncomingSharePayload
import com.chronicle.journal.core.share.ShareIntentParser
import com.chronicle.journal.domain.model.AppPreferences
import com.chronicle.journal.domain.model.ThemeMode
import com.chronicle.journal.ui.theme.ChronicleTheme

class MainActivity : ComponentActivity() {
    private var pendingSharePayload by mutableStateOf<IncomingSharePayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) {
            pendingSharePayload = ShareIntentParser.parse(intent)
        }

        val container = (application as ChronicleApplication).container
        enableEdgeToEdge()
        setContent {
            val prefs by container.preferencesRepository.preferences
                .collectAsStateWithLifecycle(initialValue = AppPreferences())

            val darkTheme = when (prefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            ChronicleTheme(
                darkTheme = darkTheme,
                dynamicColor = prefs.dynamicColorEnabled,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    MainNavigation(
                        container = container,
                        pendingShare = pendingSharePayload,
                        onClearPendingShare = { pendingSharePayload = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val parsed = ShareIntentParser.parse(intent)
        if (parsed != null) {
            pendingSharePayload = parsed
        }
    }
}
