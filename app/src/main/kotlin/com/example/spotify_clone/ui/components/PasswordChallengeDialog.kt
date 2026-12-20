package com.example.spotify_clone.ui.components

import android.app.Activity
import android.app.KeyguardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.example.spotify_clone.utils.LibraryLock
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.spotify_clone.ui.theme.SpotifyColors
import com.example.spotify_clone.ui.theme.SpotifyMixFontFamily

/** Asks for the All Songs password, or lets the user choose one the first time. */
@Composable
fun PasswordChallengeDialog(
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lock = remember { LibraryLock(context) }
    var isChoosing by remember { mutableStateOf(!lock.hasPassword) }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var isChecking by remember { mutableStateOf(false) }

    // A forgotten password can be replaced by whoever can unlock the phone itself
    val confirmPhoneLock = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            isChoosing = true
            password = ""
            error = null
        }
    }

    fun submit() {
        if (isChecking) return
        if (isChoosing && password.length < LibraryLock.MIN_LENGTH) {
            error = "Use at least ${LibraryLock.MIN_LENGTH} characters"
            return
        }
        isChecking = true
        scope.launch {
            if (isChoosing) {
                lock.setPassword(password)
                onUnlocked()
            } else if (lock.isCorrect(password)) {
                onUnlocked()
            } else {
                error = "Access Denied • Incorrect Password"
            }
            isChecking = false
        }
    }

    fun forgotPassword() {
        @Suppress("DEPRECATION")
        val intent = context.getSystemService(KeyguardManager::class.java)
            .createConfirmDeviceCredentialIntent("Reset the All Songs password", "Confirm your phone's screen lock")
        if (intent != null) confirmPhoneLock.launch(intent)
        else error = "Set a screen lock on your phone first"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SpotifyColors.surface,
        shape = RoundedCornerShape(14.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = SpotifyColors.green,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Protected Library",
                    fontFamily = SpotifyMixFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = Color.White
                )
            }
        },
        text = {
            Column {
                Text(
                    text = if (isChoosing) "Choose a password for All Songs. You'll need it each time you open the page."
                    else "Enter your password to open All Songs:",
                    fontFamily = SpotifyMixFontFamily,
                    fontSize = 13.sp,
                    color = SpotifyColors.lightGrey
                )

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        error = null
                    },
                    placeholder = {
                        Text(
                            text = if (isChoosing) "New Password" else "Enter Password",
                            fontFamily = SpotifyMixFontFamily,
                            color = SpotifyColors.lightGrey
                        )
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    singleLine = true,
                    isError = error != null,
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color(0xFF1E1E1E),
                        unfocusedContainerColor = Color(0xFF1E1E1E),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = SpotifyColors.green,
                        focusedBorderColor = SpotifyColors.green,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.15f),
                        errorBorderColor = Color(0xFFE22134)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                error?.let { message ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = message,
                        fontFamily = SpotifyMixFontFamily,
                        fontSize = 12.sp,
                        color = Color(0xFFE22134),
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (!isChoosing) {
                    TextButton(onClick = { forgotPassword() }) {
                        Text(
                            text = "Forgot password?",
                            fontFamily = SpotifyMixFontFamily,
                            fontSize = 13.sp,
                            color = SpotifyColors.lightGrey
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }) {
                Text(
                    text = if (isChoosing) "SAVE" else "UNLOCK",
                    fontFamily = SpotifyMixFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = SpotifyColors.green
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "CANCEL",
                    fontFamily = SpotifyMixFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = SpotifyColors.lightGrey
                )
            }
        }
    )
}
