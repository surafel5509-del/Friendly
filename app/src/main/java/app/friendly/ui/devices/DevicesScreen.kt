package app.friendly.ui.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import app.friendly.domain.Device
import app.friendly.ui.components.EmptyState
import app.friendly.ui.components.ErrorMessage
import app.friendly.ui.components.PremiumCard
import app.friendly.ui.components.formatBytes
import app.friendly.ui.components.formatDate

@Composable
fun DevicesScreen(viewModel: DevicesViewModel = hiltViewModel()) {
    val devices by viewModel.devices.collectAsState()
    val auth by viewModel.authState.collectAsState()
    val error by viewModel.error.collectAsState()
    val loading by viewModel.loading.collectAsState()
    var renameTarget by remember { mutableStateOf<Device?>(null) }
    var revokeTarget by remember { mutableStateOf<Device?>(null) }
    var removeTarget by remember { mutableStateOf<Device?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 24.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Devices", style = MaterialTheme.typography.headlineMedium)
                    Text("Paired phones and their measured usage", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = viewModel::refresh, enabled = !loading) { Text("Refresh") }
            }
        }
        if (loading) item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        if (auth.user == null) item { EmptyState("Sign in to manage devices", "Device registration and pairing require an authenticated Supabase account.") }
        if (devices.isEmpty() && auth.user != null) item { EmptyState("No devices yet", "Register this phone from Connect or pull to refresh after signing in.") }
        items(devices, key = { it.id }) { device ->
            PremiumCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(device.name, style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (device.revoked) "Access revoked" else if (device.online) "Seen in the last 5 minutes" else "Offline or last seen ${formatDate(device.lastSeenAt?.toEpochMilli())}",
                            color = if (device.online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    IconButton(onClick = { renameTarget = device }) { Icon(Icons.Rounded.Edit, contentDescription = "Rename ${device.name}") }
                }
                Text("Download ${formatBytes(device.totalRxBytes)} · Upload ${formatBytes(device.totalTxBytes)}", modifier = Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!device.revoked) OutlinedButton(onClick = { revokeTarget = device }) { Text("Revoke") }
                    TextButton(onClick = { removeTarget = device }) { Icon(Icons.Rounded.Delete, contentDescription = null); Text("Remove") }
                }
            }
        }
        error?.let { item { ErrorMessage(it) } }
    }
    val target = renameTarget
    if (target != null) {
        var name by remember { mutableStateOf(target!!.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename device") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Device name") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { Button(onClick = { viewModel.rename(target!!, name); renameTarget = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }
    revokeTarget?.let { device ->
        AlertDialog(
            onDismissRequest = { revokeTarget = null },
            title = { Text("Revoke access?") },
            text = { Text("${device.name} will no longer be able to use approved pairing sessions.") },
            confirmButton = { Button(onClick = { viewModel.revoke(device); revokeTarget = null }) { Text("Revoke") } },
            dismissButton = { TextButton(onClick = { revokeTarget = null }) { Text("Cancel") } }
        )
    }
    removeTarget?.let { device ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text("Remove device?") },
            text = { Text("This revokes access and removes ${device.name} from your account. This cannot be undone.") },
            confirmButton = { Button(onClick = { viewModel.remove(device); removeTarget = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removeTarget = null }) { Text("Cancel") } }
        )
    }
}
