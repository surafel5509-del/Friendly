package app.friendly.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.friendly.data.AuthUiState

@Composable
fun AccountDialog(
    authState: AuthUiState,
    onDismiss: () -> Unit,
    onSignIn: (String, String) -> Unit,
    onSignUp: (String, String, String) -> Unit
) {
    var signUp by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var displayName by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (signUp) "Create your account" else "Welcome back") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (signUp) OutlinedTextField(
                    value = displayName, onValueChange = { displayName = it }, label = { Text("Display name") },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), singleLine = true
                )
                OutlinedTextField(
                    value = email, onValueChange = { email = it }, label = { Text("Email") },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), singleLine = true
                )
                OutlinedTextField(
                    value = password, onValueChange = { password = it }, label = { Text("Password") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
                if (authState.error != null) ErrorMessage(authState.error!!)
                if (authState.needsEmailConfirmation) Text("Confirm your email in the message from Supabase, then sign in.", modifier = Modifier.padding(top = 12.dp))
                TextButton(onClick = { signUp = !signUp }) { Text(if (signUp) "Already have an account? Sign in" else "New here? Create an account") }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (signUp) onSignUp(email, password, displayName) else onSignIn(email, password) },
                enabled = !authState.loading
            ) { Text(if (authState.loading) "Please wait…" else if (signUp) "Create account" else "Sign in") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
