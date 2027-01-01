package com.abrar.motolog.ui.settings

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.core.net.toUri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class PrivacySection(
    val title: String,
    val body: String
)

private val PRIVACY_POLICY_SECTIONS = listOf(
    PrivacySection(
        title = "1. On-Device Only Storage",
        body = "Your rides, GPS track points, garage motorcycles, maintenance schedules, fuel logs, and settings stay strictly inside your phone's local Room database and DataStore preferences. MotoLog has no user accounts and operates no remote cloud storage servers."
    ),
    PrivacySection(
        title = "2. Location Access Strictly While Riding",
        body = "MotoLog requests fine/coarse GPS and a foreground location service only when you tap Start. Pressing Stop immediately removes location updates, stops the foreground service, and clears the notification. MotoLog never accesses background location."
    ),
    PrivacySection(
        title = "3. Network Connections & Maps",
        body = "Routes are planned on your phone from road data you download once (BRouter, OpenStreetMap). Network calls are made only for OpenFreeMap map tiles, road-data downloads from brouter.de, place searches (Photon), and, if you allow the online backup, route requests to the public OSRM server when an area's road data is not on your phone. These servers see the map area or the start and end points of that request, never your account or ride history."
    ),
    PrivacySection(
        title = "4. Exports, Backups & Auto-Backup Exclusion",
        body = "You control all GPX, CSV, and ZIP exports through Android's file picker. Android cloud auto-backup explicitly excludes the Room location database so your ride history is never silently uploaded."
    ),
    PrivacySection(
        title = "5. Zero Ads, Analytics, or Data Selling",
        body = "MotoLog contains no ads, no third-party tracking SDKs, and no behavioral analytics."
    ),
    PrivacySection(
        title = "6. Managing & Deleting Your Data",
        body = "Delete individual rides in History, clear app storage in Android settings, or uninstall MotoLog to erase all stored rides, motorcycles, and cached tiles immediately."
    ),
    PrivacySection(
        title = "7. Contact",
        body = "Maintained by @Imagiyy. Questions or privacy inquiries: zuwiabrar@gmail.com"
    )
)

/**
 * In-app offline-readable Privacy Policy screen with an optional link to the public web summary.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyPolicyScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    BackHandler(onBack = onNavigateBack)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Privacy Policy",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Navigate back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "MotoLog stores all GPS ride tracks and garage records on your device only.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                )
            }

            items(PRIVACY_POLICY_SECTIONS) { section ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = section.body,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = {
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW, PRIVACY_POLICY_URL.toUri())
                            context.startActivity(intent)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 24.dp)
                ) {
                    Text("View Public Summary on GitHub")
                }
            }
        }
    }
}

