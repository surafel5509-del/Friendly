package app.friendly.ui.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import app.friendly.domain.ConnectionSession
import app.friendly.ui.components.EmptyState
import app.friendly.ui.components.PremiumCard
import app.friendly.ui.components.formatBytes
import app.friendly.ui.components.formatDate
import app.friendly.ui.components.formatDuration

@Composable
fun ActivityScreen(viewModel: ActivityViewModel = hiltViewModel()) {
    val sessions by viewModel.sessions.collectAsState()
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 24.dp)
    ) {
        item {
            Text("Activity", style = MaterialTheme.typography.headlineMedium)
            Text("Your measured connection history", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
        if (sessions.isEmpty()) item { EmptyState("No connection history", "A session appears here only after the tunnel passes verification.") }
        items(sessions, key = { it.id }) { session -> SessionCard(session) }
    }
}

@Composable
private fun SessionCard(session: ConnectionSession) {
    PremiumCard {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Session ${session.id.take(8)}", style = MaterialTheme.typography.titleLarge)
                Text(formatDate(session.startedAt.toEpochMilli()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(if (session.endedAt == null) "Active" else formatDuration(session.durationSeconds), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
        }
        Row(modifier = Modifier.padding(top = 16.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Download", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatBytes(session.rxBytes), style = MaterialTheme.typography.titleMedium)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Upload", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatBytes(session.txBytes), style = MaterialTheme.typography.titleMedium)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Method", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (session.method.name == "UNKNOWN") "Not measured" else session.method.name.lowercase(), style = MaterialTheme.typography.titleMedium)
            }
        }
        if (session.failureCount > 0 || session.reconnectionCount > 0) {
            Text("${session.failureCount} failures · ${session.reconnectionCount} reconnections", modifier = Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        session.failureMessage?.let { Text(it, modifier = Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
