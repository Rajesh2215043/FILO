package com.filo.filemanager.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EnhancedEncryption
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filo.filemanager.AuthReason
import com.filo.filemanager.R
import com.filo.filemanager.ui.expressive.ExpressiveTheme
import com.filo.filemanager.ui.expressive.ExpressiveTokens
import com.filo.filemanager.ui.expressive.OrionShapes
import com.filo.filemanager.ui.expressive.OrionTonalIcon
import com.filo.filemanager.ui.theme.LocalAppFont

@Composable
fun AuthDialog(
    reason: AuthReason?,
    errorMessage: String?,
    isBiometricEnabled: Boolean,
    isDefaultPassword: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (password: String?) -> Unit,
    onShowToast: ((String) -> Unit)? = null
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }
    val prefs = remember { context.getSharedPreferences("sift_prefs", Context.MODE_PRIVATE) }
    val biometricActive = isBiometricEnabled || prefs.getBoolean("lock_biometric_enabled", false)
    val biometricReady = remember(context) {
        checkBiometricAvailability(context) == BiometricAvailability.READY || canAuthenticateDeviceCredential(context)
    }

    var password by remember { mutableStateOf("") }
    var biometricHint by remember { mutableStateOf<String?>(null) }

    val titleText = if (reason == AuthReason.OPEN_VAULT) "Unlock Vault" else "Authenticate"
    val subtitleText = if (reason == AuthReason.OPEN_VAULT) {
        "Verify your identity to access Vault"
    } else {
        "Use your fingerprint or lock password"
    }

    fun triggerBiometric() {
        val hostActivity = activity ?: return
        launchBiometricPrompt(
            activity = hostActivity,
            title = titleText,
            subtitle = subtitleText,
            onSuccess = { onConfirm(null) },
            onFallbackToPassword = { msg ->
                if (!msg.isNullOrBlank()) {
                    biometricHint = msg
                    onShowToast?.invoke(msg)
                }
            }
        )
    }

    LaunchedEffect(biometricActive, activity) {
        if (biometricActive && biometricReady && activity != null) {
            triggerBiometric()
        }
    }

    GradientAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.container,
        shape = RoundedCornerShape(28.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OrionTonalIcon(
                    icon = if (reason == AuthReason.OPEN_VAULT) Icons.Outlined.EnhancedEncryption else Icons.Outlined.Lock,
                    accent = if (reason == AuthReason.OPEN_VAULT) ExpressiveTokens.OrionIndigo else ExpressiveTokens.OrionAmber,
                    size = 40.dp,
                    shape = OrionShapes.Cookie9Shape
                )
                Column {
                    Text(
                        text = titleText,
                        fontFamily = LocalAppFont.current,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                    if (isDefaultPassword) {
                        Text(
                            text = stringResource(R.string.auth_default_password_hint),
                            fontFamily = LocalAppFont.current,
                            fontSize = 11.5.sp,
                            color = colors.muted
                        )
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.enter_global_password)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.line.copy(alpha = 0.5f),
                        focusedTextColor = colors.text,
                        unfocusedTextColor = colors.text
                    )
                )
                if (biometricActive && biometricReady && activity != null) {
                    OutlinedButton(
                        onClick = { triggerBiometric() },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colors.line.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Fingerprint,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.auth_use_fingerprint),
                            fontFamily = LocalAppFont.current,
                            fontWeight = FontWeight.Medium,
                            color = colors.text
                        )
                    }
                }
                if (biometricHint != null) {
                    Text(
                        text = biometricHint!!,
                        fontFamily = LocalAppFont.current,
                        color = colors.muted,
                        fontSize = 12.sp
                    )
                }
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        fontFamily = LocalAppFont.current,
                        color = ExpressiveTokens.OrionRose,
                        fontSize = 13.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (password.isNotEmpty()) {
                        onConfirm(password)
                    }
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink)
            ) {
                Text(stringResource(R.string.verify_action), fontFamily = LocalAppFont.current, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), fontFamily = LocalAppFont.current, color = colors.muted)
            }
        }
    )
}

@Composable
fun AppLockOverlay(
    isBiometricEnabled: Boolean,
    isDefaultPassword: Boolean,
    errorMessage: String?,
    onUnlock: (password: String?) -> Unit
) {
    val colors = ExpressiveTheme.colors
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }
    val prefs = remember { context.getSharedPreferences("sift_prefs", Context.MODE_PRIVATE) }
    val biometricActive = isBiometricEnabled || prefs.getBoolean("lock_biometric_enabled", false)
    val biometricReady = remember(context) {
        checkBiometricAvailability(context) == BiometricAvailability.READY || canAuthenticateDeviceCredential(context)
    }

    var password by remember { mutableStateOf("") }
    var biometricHint by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = true) {}

    val bioTitle = stringResource(R.string.auth_unlock_filo)
    val bioSubtitle = stringResource(R.string.auth_verify_identity)

    fun triggerBiometric() {
        val hostActivity = activity ?: return
        launchBiometricPrompt(
            activity = hostActivity,
            title = bioTitle,
            subtitle = bioSubtitle,
            onSuccess = { onUnlock(null) },
            onFallbackToPassword = { msg ->
                if (!msg.isNullOrBlank()) {
                    biometricHint = msg
                }
            }
        )
    }

    LaunchedEffect(biometricActive, activity) {
        if (biometricActive && biometricReady && activity != null) {
            triggerBiometric()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = colors.bg
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(30.dp))
                    .background(colors.container)
                    .border(1.dp, colors.line.copy(alpha = colors.lineAlpha), RoundedCornerShape(30.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OrionTonalIcon(
                    icon = Icons.Outlined.Lock,
                    accent = ExpressiveTokens.OrionIndigo,
                    size = 64.dp,
                    shape = OrionShapes.Cookie9Shape
                )

                Text(
                    text = stringResource(R.string.auth_filo_locked),
                    fontFamily = LocalAppFont.current,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text
                )

                Text(
                    text = if (biometricActive && biometricReady) {
                        "Use fingerprint or your lock password to unlock"
                    } else {
                        "Enter your lock password to unlock"
                    },
                    fontFamily = LocalAppFont.current,
                    fontSize = 13.sp,
                    color = colors.muted,
                    textAlign = TextAlign.Center
                )

                if (isDefaultPassword) {
                    Text(
                        text = stringResource(R.string.auth_default_password_hint),
                        fontFamily = LocalAppFont.current,
                        fontSize = 12.sp,
                        color = colors.accent
                    )
                }

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.enter_global_password)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.card,
                        unfocusedContainerColor = colors.card,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.line.copy(alpha = colors.lineAlpha),
                        focusedTextColor = colors.text,
                        unfocusedTextColor = colors.text
                    )
                )

                if (biometricHint != null) {
                    Text(
                        text = biometricHint!!,
                        fontFamily = LocalAppFont.current,
                        color = colors.muted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        fontFamily = LocalAppFont.current,
                        color = ExpressiveTokens.OrionRose,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }

                Button(
                    onClick = {
                        if (password.isNotEmpty()) {
                            onUnlock(password)
                        }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.ink),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        text = stringResource(R.string.unlock_action),
                        fontFamily = LocalAppFont.current,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                }

                if (biometricActive && biometricReady && activity != null) {
                    OutlinedButton(
                        onClick = { triggerBiometric() },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colors.line.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Fingerprint,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.auth_use_fingerprint),
                            fontFamily = LocalAppFont.current,
                            fontWeight = FontWeight.Medium,
                            color = colors.text
                        )
                    }
                }
            }
        }
    }
}
