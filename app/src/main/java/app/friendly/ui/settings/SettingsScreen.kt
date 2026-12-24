package app.friendly.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import app.friendly.data.AuthUiState
import app.friendly.data.preferences.ThemeMode
import app.friendly.ui.components.AccountDialog
import app.friendly.ui.components.PremiumCard
import app.friendly.ui.components.SectionHeading

@Composable
fun SettingsScreen(onNavigate: (String) -> Unit = {}, viewModel: SettingsViewModel = hiltViewModel()) {
    val preferences by viewModel.preferences.collectAsState()
    val auth by viewModel.authState.collectAsState()
    val connection by viewModel.connectionState.collectAsState()
    val message by viewModel.message.collectAsState()
    var showAccount by rememberSaveable { mutableStateOf(false) }
    var deviceName by rememberSaveable { mutableStateOf(preferences.deviceName) }
    var dataLimit by rememberSaveable { mutableStateOf(if (preferences.dataLimitBytes == 0L) "" else preferences.dataLimitBytes.toString()) }
    LaunchedEffect(preferences.deviceName) { deviceName = preferences.deviceName }
    LaunchedEffect(preferences.dataLimitBytes) {
        dataLimit = if (preferences.dataLimitBytes == 0L) "" else preferences.dataLimitBytes.toString()
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(preferences.notificationsEnabled) {
        if (preferences.notificationsEnabled && Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 24.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
            Text("Account, privacy, and connection preferences", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
        item {
            PremiumCard {
                SectionHeading("Account", if (viewModel.isConfigured) "Supabase authentication" else "Backend not configured")
                if (auth.user == null) Button(onClick = { showAccount = true }) { Text("Sign in or create account") }
                else {
                    Text(auth.user!!.email ?: auth.user!!.displayName, style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = viewModel::signOut, modifier = Modifier.padding(top = 12.dp)) { Text("Sign out") }
                }
            }
        }
        item {
            PremiumCard {
                SectionHeading("Appearance", "Choose light, dark, or follow the system")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeChoice("System", preferences.themeMode == ThemeMode.SYSTEM) { viewModel.setTheme(ThemeMode.SYSTEM) }
                    ThemeChoice("Light", preferences.themeMode == ThemeMode.LIGHT) { viewModel.setTheme(ThemeMode.LIGHT) }
                    ThemeChoice("Dark", preferences.themeMode == ThemeMode.DARK) { viewModel.setTheme(ThemeMode.DARK) }
                }
            }
        }
        item {
            PremiumCard {
                SectionHeading("Connection", "Recovery and usage controls")
                PreferenceSwitch("Auto-reconnect", "Retry failed tunnels with bounded backoff", preferences.autoReconnect) { viewModel.setAutoReconnect(it) }
                PreferenceSwitch("Notifications", "Request notification access for connection updates", preferences.notificationsEnabled) { viewModel.setNotifications(it) }
                OutlinedTextField(value = deviceName, onValueChange = { deviceName = it }, label = { Text("Device name") }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp), singleLine = true)
                Button(onClick = { viewModel.setDeviceName(deviceName) }, modifier = Modifier.padding(top = 8.dp)) { Text("Save device name") }
                OutlinedTextField(value = dataLimit, onValueChange = { dataLimit = it.filter { char -> char.isDigit() } }, label = { Text("Data limit in bytes (0 = unlimited)") }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp), singleLine = true)
                Button(onClick = { viewModel.setDataLimit(dataLimit) }, modifier = Modifier.padding(top = 8.dp)) { Text("Save data limit") }
            }
        }
        item {
            PremiumCard {
                SectionHeading("Security & privacy", "Designed into this build")
                Text("• Device and WireGuard private keys are encrypted with Android Keystore.\n• Pairing codes are high-entropy, short-lived, and hashed by Supabase.\n• Row Level Security restricts device and session access.\n• No service-role key is included in the APK.\n• Realtime carries control events only, never VPN traffic.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            PremiumCard {
                SectionHeading("Help & diagnostics", "Actual state from this device")
                Text("Network: ${viewModel.networkDescription}\nVPN: ${connection.status.name.lowercase()}\nSupabase: ${if (viewModel.isConfigured) "configured" else "not configured"}\nProvider forwarding: ${if (viewModel.providerCapability.providerForwardingAvailable) "available" else "unavailable on stock Android"}\nApp version: ${viewModel.version}", style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { onNavigate("connect") }, modifier = Modifier.padding(top = 12.dp)) { Text("Open connection diagnostics") }
            }
        }
        item {
            PremiumCard {
                SectionHeading("About Friendly", "A security-conscious internet sharing project")
                Text("Full provider forwarding requires a privileged rooted gateway or a separately operated gateway. TCP/HTTPS compatibility mode is not represented as full TCP, UDP, DNS, and QUIC support. Real-device testing is required before release.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        message?.let { item { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(8.dp)) } }
    }
    if (showAccount) AccountDialog(
        authState = auth,
        onDismiss = { showAccount = false },
        onSignIn = { email, password -> viewModel.signIn(email, password) },
        onSignUp = { email, password, name -> viewModel.signUp(email, password, name) }
    )
}

@Composable
private fun ThemeChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) Button(onClick = onClick) { Text(label) } else OutlinedButton(onClick = onClick) { Text(label) }
}

@Composable
private fun PreferenceSwitch(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
