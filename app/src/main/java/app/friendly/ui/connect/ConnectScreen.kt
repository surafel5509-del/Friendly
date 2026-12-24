package app.friendly.ui.connect

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import app.friendly.data.AuthUiState
import app.friendly.domain.ConnectionStatus
import app.friendly.network.PairingSession
import app.friendly.ui.components.AccountDialog
import app.friendly.ui.components.ErrorMessage
import app.friendly.ui.components.PremiumCard
import app.friendly.ui.components.QrCodeImage
import app.friendly.ui.components.SectionHeading
import app.friendly.ui.components.StatusPill

@Composable
fun ConnectScreen(viewModel: ConnectViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val auth by viewModel.authState.collectAsState()
    val connection by viewModel.connectionState.collectAsState()
    val context = LocalContext.current
    var showAccount by rememberSaveable { mutableStateOf(false) }
    var showJoinForm by rememberSaveable { mutableStateOf(false) }
    var showGatewayForm by rememberSaveable { mutableStateOf(false) }
    var gatewayPublicKey by rememberSaveable { mutableStateOf("") }
    var gatewayEndpointHost by rememberSaveable { mutableStateOf("") }
    var gatewayEndpointPort by rememberSaveable { mutableStateOf("51820") }
    var sessionId by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        if (result.contents != null) viewModel.scanInvite(result.contents)
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.decodeQrImage(uri)
    }
    val vpnPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        viewModel.onVpnPermissionResult(result.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(state.vpnPermissionIntent) {
        state.vpnPermissionIntent?.let { vpnPermission.launch(it) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 24.dp)
    ) {
        item {
            Text("Connect", style = MaterialTheme.typography.headlineMedium)
            Text("Pair securely. Verify before you connect.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
        item {
            if (!viewModel.isConfigured) ErrorMessage("Supabase is not configured. Add the public URL and publishable key to local.properties; never add a service-role key.")
            PremiumCard {
                SectionHeading("Account", "Authentication protects every pairing request")
                if (auth.user == null) {
                    Button(onClick = { showAccount = true }, modifier = Modifier.fillMaxWidth()) { Text("Sign in or create account") }
                } else {
                    Text(auth.user!!.email ?: auth.user!!.displayName, style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = viewModel::signOut, modifier = Modifier.padding(top = 12.dp)) { Text("Sign out") }
                }
            }
        }
        item {
            PremiumCard {
                SectionHeading("Share My Internet", "Provider and external gateway")
                Text("A stock Android phone cannot provide rootless kernel forwarding/NAT for another device. You can create an invite for a separately operated, authorized WireGuard gateway instead; this phone is not represented as the forwarding gateway.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = viewModel::checkProviderCapability, modifier = Modifier.padding(top = 16.dp)) { Text("Why is provider mode unavailable?") }
                OutlinedButton(onClick = { showGatewayForm = !showGatewayForm }, modifier = Modifier.padding(top = 8.dp)) { Text("Create external gateway invite") }
                if (showGatewayForm) {
                    Text("Enter only the gateway's public configuration. Never enter a gateway or device private key.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
                    OutlinedTextField(value = gatewayPublicKey, onValueChange = { gatewayPublicKey = it }, label = { Text("Gateway WireGuard public key") }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), singleLine = true)
                    Text("Use the gateway's public key: 44 Base64 characters ending in =. Never paste a private key.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = gatewayEndpointHost, onValueChange = { gatewayEndpointHost = it }, label = { Text("Gateway host or IP") }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), singleLine = true)
                    Text("DNS name or IP only; do not include https:// or a path. IPv6 brackets are optional.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = gatewayEndpointPort, onValueChange = { gatewayEndpointPort = it }, label = { Text("Gateway UDP port") }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), singleLine = true)
                    Text("UDP port from 1 to 65535. The default is 51820.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { viewModel.createProviderInvite(gatewayPublicKey, gatewayEndpointHost, gatewayEndpointPort) }, enabled = !state.loading, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Create pairing invite") }
                }
            }
        }
        item {
            PremiumCard {
                SectionHeading("Connect to Internet", "Receiver mode")
                Text("Scan a provider invite, upload its QR image, or paste the full invite link.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(modifier = Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { scanner.launch(ScanOptions()) }, enabled = !state.loading, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null)
                        Text("  Scan QR")
                    }
                    OutlinedButton(onClick = { imagePicker.launch("image/*") }, enabled = !state.loading, modifier = Modifier.weight(1f)) {
                        Text("Upload QR")
                    }
                }
                Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.pasteInvite(clipboard.getText()?.text) },
                        enabled = !state.loading,
                        modifier = Modifier.weight(1f)
                    ) { Text("Paste invite") }
                    OutlinedButton(onClick = { showJoinForm = !showJoinForm }, modifier = Modifier.weight(1f)) {
                        Text("Enter code")
                    }
                }
                if (showJoinForm) {
                    OutlinedTextField(value = sessionId, onValueChange = { sessionId = it }, label = { Text("Session ID") }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp), singleLine = true)
                    OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Pairing code") }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), singleLine = true)
                    Button(onClick = { viewModel.join(sessionId, code) }, enabled = !state.loading, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Join pairing session") }
                }
            }
        }
        state.invite?.let { invite ->
            item {
                PremiumCard {
                    SectionHeading("Your secure invite", "This code expires after 10 minutes")
                    QrCodeImage(invite.toUri(), modifier = Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally))
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(invite.code, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = {
                            clipboard.setText(AnnotatedString(invite.toUri()))
                        }) { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy invite link") }
                    }
                    Button(onClick = viewModel::shareInvite, enabled = !state.loading, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        Text("Share QR image")
                    }
                    Text("Sharing includes a PNG QR image and the invite link. The link expires after 10 minutes.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        state.session?.let { session ->
            item { PairingSessionCard(session, auth, viewModel) }
        }
        if (connection.status != ConnectionStatus.DISCONNECTED) {
            item {
                PremiumCard {
                    StatusPill(connection.status)
                    Text(connection.message ?: "", modifier = Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
                    if (connection.status == ConnectionStatus.CONNECTING || connection.status == ConnectionStatus.VERIFYING || connection.status == ConnectionStatus.RECONNECTING) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
                    }
                    OutlinedButton(onClick = viewModel::disconnect, modifier = Modifier.padding(top = 12.dp)) { Text("Disconnect") }
                }
            }
        }
        state.error?.let { item { ErrorMessage(it) } }
        state.notice?.let { item { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(8.dp)) } }
        if (state.loading) item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
    }
    if (showAccount) AccountDialog(
        authState = auth,
        onDismiss = { showAccount = false },
        onSignIn = { email, password -> viewModel.signIn(email, password) },
        onSignUp = { email, password, name -> viewModel.signUp(email, password, name) }
    )
}

@Composable
private fun PairingSessionCard(session: PairingSession, auth: AuthUiState, viewModel: ConnectViewModel) {
    PremiumCard {
        SectionHeading("Pairing ${session.id.take(8)}", session.status.replace('_', ' ').lowercase())
        if (session.status == "PENDING_APPROVAL" && auth.user?.id == session.providerId) {
            Button(onClick = viewModel::approve, modifier = Modifier.fillMaxWidth()) { Text("Approve connection") }
            OutlinedButton(onClick = viewModel::revoke, modifier = Modifier.padding(top = 8.dp)) { Text("Reject") }
        }
        if (session.status == "APPROVED" && auth.user?.id == session.receiverId) {
            Text("The provider approved this session. Android VPN consent is next.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = viewModel::requestConnection, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Connect with VPN") }
        }
        if (session.status == "APPROVED" && auth.user?.id == session.providerId) {
            Text("Approved. The paired receiver can now request a VPN connection through the external gateway.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(onClick = viewModel::revoke, modifier = Modifier.padding(top = 8.dp)) { Text("Cancel pairing") }
    }
}
