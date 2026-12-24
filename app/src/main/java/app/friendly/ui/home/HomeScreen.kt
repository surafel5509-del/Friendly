package app.friendly.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import app.friendly.domain.ConnectionSession
import app.friendly.domain.ConnectionStatus
import app.friendly.ui.components.EmptyState
import app.friendly.ui.components.PremiumCard
import app.friendly.ui.components.SectionHeading
import app.friendly.ui.components.StatusPill
import app.friendly.ui.components.formatBytes
import app.friendly.ui.components.formatDuration
import app.friendly.ui.components.formatSpeed

@Composable
fun HomeScreen(onNavigate: (String) -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val connection by viewModel.connectionState.collectAsState()
    val sessions by viewModel.recentSessions.collectAsState()
    val devices by viewModel.devices.collectAsState()
    val auth by viewModel.authState.collectAsState()
    val usage = connection.usage
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Hello${auth.user?.displayName?.let { ", $it" } ?: ""}", style = MaterialTheme.typography.headlineSmall)
                    Text("Your internet, under your control.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
                Box(
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(auth.user?.displayName?.firstOrNull()?.uppercaseChar()?.toString() ?: "F", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            PremiumCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ConnectionOrb(status = connection.status, modifier = Modifier.size(112.dp))
                    Column(modifier = Modifier.padding(start = 18.dp).weight(1f)) {
                        StatusPill(connection.status)
                        Text(
                            when (connection.status) {
                                ConnectionStatus.CONNECTED -> "Internet is connected"
                                ConnectionStatus.VERIFYING -> "Checking the data path"
                                ConnectionStatus.CONNECTING, ConnectionStatus.RECONNECTING -> "Establishing a secure tunnel"
                                ConnectionStatus.ERROR -> "Connection needs attention"
                                ConnectionStatus.DISCONNECTING -> "Disconnecting"
                                ConnectionStatus.DISCONNECTED -> "You are offline"
                            },
                            modifier = Modifier.padding(top = 12.dp),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(connection.message ?: "Start a pairing session to begin.", modifier = Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(modifier = Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Metric("Download", usage?.let { formatSpeed(it.downloadBps) } ?: "—")
                    Metric("Upload", usage?.let { formatSpeed(it.uploadBps) } ?: "—")
                    Metric("Transferred", usage?.let { formatBytes(it.rxBytes + it.txBytes) } ?: "—")
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { onNavigate("connect") }, modifier = Modifier.weight(1f).height(52.dp)) { Text("Connect") }
                OutlinedButton(onClick = { onNavigate("settings") }, modifier = Modifier.weight(1f).height(52.dp)) { Text("Settings") }
            }
        }
        item {
            PremiumCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Devices online", style = MaterialTheme.typography.titleMedium)
                        Text("Based on recent authenticated heartbeats", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(devices.count { it.online && !it.revoked }.toString(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        item { SectionHeading("Recent activity", "Measured sessions, newest first") }
        if (sessions.isEmpty()) {
            item { EmptyState("No sessions yet", "Completed connections and measured usage will appear here.") }
        } else {
            items(sessions.take(4), key = { it.id }) { session -> SessionRow(session) }
        }
    }
}

@Composable
private fun ConnectionOrb(status: ConnectionStatus, modifier: Modifier = Modifier) {
    val scale by animateFloatAsState(if (status == ConnectionStatus.CONNECTED) 1.05f else 1f, label = "orb")
    Box(modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape).background(
        Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary))
    ), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Lan, contentDescription = null, tint = Color.White, modifier = Modifier.size(44.dp))
    }
}

@Composable
private fun RowScope.Metric(label: String, value: String) {
    Column(modifier = Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, modifier = Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}

@Composable
private fun SessionRow(session: ConnectionSession) {
    PremiumCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Connection ${session.id.take(8)}", style = MaterialTheme.typography.titleMedium)
                Text("${formatDuration(session.durationSeconds)} · ${formatBytes(session.rxBytes + session.txBytes)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Rounded.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}
