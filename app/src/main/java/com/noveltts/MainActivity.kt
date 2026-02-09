package com.noveltts

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.rememberNavController
import com.noveltts.ui.navigation.NavGraph
import com.noveltts.ui.navigation.Routes
import com.noveltts.ui.theme.NovelTTSTheme
import com.noveltts.ui.viewmodel.PlayerViewModel

class MainActivity : ComponentActivity() {

    private var pendingUrl by mutableStateOf<String?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Whether granted or not, proceed - notification is optional for the core experience
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Request notification permission on Android 13+
        requestNotificationPermission()

        // Handle incoming share intent
        pendingUrl = extractUrlFromIntent(intent)

        setContent {
            NovelTTSTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val navController = rememberNavController()
                    val playerViewModel: PlayerViewModel = viewModel()

                    NavGraph(
                        navController = navController,
                        initialUrl = pendingUrl,
                        playerViewModel = playerViewModel
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        val url = extractUrlFromIntent(intent)
        if (!url.isNullOrBlank()) {
            pendingUrl = url
            // Navigate to player with the new URL
            // This will be picked up by recomposition
        }
    }

    private fun extractUrlFromIntent(intent: Intent?): String? {
        if (intent == null) return null

        // Handle SEND action (share from browser)
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return null
            return extractFirstUrl(text)
        }

        // Handle VIEW action (direct URL open)
        if (intent.action == Intent.ACTION_VIEW) {
            return intent.data?.toString()
        }

        // Handle "open_player" from notification
        if (intent.getBooleanExtra("open_player", false)) {
            return intent.getStringExtra("chapter_url")
        }

        return null
    }

    private fun extractFirstUrl(text: String): String? {
        // Match http/https URLs
        val urlPattern = Regex("""https?://[^\s<>"{}|\\^`\[\]]+""")
        return urlPattern.find(text)?.value
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
