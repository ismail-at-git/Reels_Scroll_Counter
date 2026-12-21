package com.scrollless.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val Muted = Color(0xFF9AA4B2)
private val CardColor = Color(0xFF181B22)

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onOpenAccessibilitySettings: () -> Unit,
    onExportDiagnostics: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refresh()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("ScrollLess", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            Text(state.dateLabel, style = MaterialTheme.typography.bodyMedium, color = Muted)
        }

        if (!state.settings.consentGiven) {
            item {
                SectionCard {
                    Text("Before you start", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "ScrollLess uses Android's accessibility service to notice when the Instagram " +
                            "Reels viewer is open and to count confirmed Reel presentations. Everything stays " +
                            "on this phone: no account, no network, no analytics. Screen text is not stored. " +
                            "You can pause tracking or revoke the service at any time.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Muted,
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        viewModel.giveConsent()
                        onOpenAccessibilitySettings()
                    }) {
                        Text("I understand, open accessibility settings")
                    }
                }
            }
        }

        item {
            SectionCard {
                Text("Reels today", style = MaterialTheme.typography.titleSmall, color = Muted)
                Text(
                    state.todayCount.toString(),
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        item {
            SectionCard {
                Text("Status", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                StatusRow("Accessibility service enabled", state.accessibilityEnabled)
                StatusRow("Service connected", state.serviceConnected)
                StatusRow("Viewer active now", state.viewerActive)
                StatusRow("Tracking enabled", state.settings.trackingEnabled)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Instagram: " + (state.instagramVersion?.let { "version $it" } ?: "not detected"),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                Text(state.detectorStatus, style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }

        item {
            SectionCard {
                Text("Controls", style = MaterialTheme.typography.titleMedium)
                SettingSwitch("Tracking", state.settings.trackingEnabled, viewModel::setTracking)
                SettingSwitch("Floating counter", state.settings.overlayEnabled, viewModel::setOverlay)
                SettingSwitch("Diagnostics log (off by default)", state.settings.diagnosticsEnabled, viewModel::setDiagnostics)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenAccessibilitySettings, modifier = Modifier.fillMaxWidth()) {
                    Text("Open accessibility settings")
                }
                OutlinedButton(onClick = viewModel::resetOverlayPosition, modifier = Modifier.fillMaxWidth()) {
                    Text("Reset counter position")
                }
                OutlinedButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Open app settings (battery, autostart)")
                }
            }
        }

        item {
            SectionCard {
                Text("Diagnostics", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Structural evidence only: resource IDs, class names, geometry and decision reasons. " +
                        "No screen text. Capture the next Instagram window only when you ask for it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = viewModel::requestStructureCapture, modifier = Modifier.fillMaxWidth()) {
                    Text("Capture Instagram window structure")
                }
                OutlinedButton(onClick = onExportDiagnostics, modifier = Modifier.fillMaxWidth()) {
                    Text("Export diagnostics log")
                }
                OutlinedButton(onClick = viewModel::clearDiagnostics, modifier = Modifier.fillMaxWidth()) {
                    Text("Clear diagnostics log")
                }
            }
        }

        item {
            Text("History", style = MaterialTheme.typography.titleMedium)
        }
        if (state.history.isEmpty()) {
            item {
                Text("No records yet.", style = MaterialTheme.typography.bodyMedium, color = Muted)
            }
        }
        items(state.history, key = { it.dayKey }) { day ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(day.dayKey, style = MaterialTheme.typography.bodyLarge)
                Text(day.count.toString(), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardColor),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun StatusRow(label: String, ok: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(
            if (ok) "Yes" else "No",
            style = MaterialTheme.typography.bodyMedium,
            color = if (ok) MaterialTheme.colorScheme.primary else Muted,
        )
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
