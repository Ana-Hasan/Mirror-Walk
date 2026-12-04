package com.mirrorwalk.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.firebase.auth.FirebaseUser
import com.mirrorwalk.auth.AuthUiState
import com.mirrorwalk.auth.AuthViewModel
import com.mirrorwalk.data.UserProfile
import com.mirrorwalk.data.isValidUsername
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale

@Composable
fun AuthScreen(state: AuthUiState, viewModel: AuthViewModel) {
    val context = LocalContext.current
    val activity = context.findActivity()
    var phoneNumber by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var phoneMode by remember { mutableStateOf(false) }

    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MirrorWalkWordmark(
                label = "MIRRORWALK",
                logoSize = 56.dp,
                fontSize = 22.sp,
                letterSpacing = 1.5.sp,
                color = MaterialTheme.colorScheme.secondary
            )
            Spacer(Modifier.height(18.dp))
            Text("Your runs, your story", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Text("Sign in to create your profile and keep it synced.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(28.dp))

            if (!phoneMode) {
                OutlinedButton(
                    onClick = { activity?.let(viewModel::signInWithGoogle) },
                    enabled = !state.busy && activity != null,
                    modifier = Modifier.fillMaxWidth().height(54.dp).tapFeedback(),
                    colors = mirrorOutlinedButtonColors(),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                ) {
                    if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text("Continue with Google", fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = { phoneMode = true; viewModel.clearError() }, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) {
                    Text("Use phone number instead")
                }
            } else {
                Text("Phone number sign-in", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Your number is sent to Google/Firebase to verify sign-in and prevent abuse.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it },
                    label = { Text("Phone number with country code") },
                    placeholder = { Text("+1 650 555 3434") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    enabled = state.verificationId == null,
                    modifier = Modifier.fillMaxWidth()
                )
                if (state.verificationId == null) {
                    Button(
                        onClick = { activity?.let { viewModel.sendPhoneCode(it, phoneNumber) } },
                        enabled = !state.busy && activity != null && phoneNumber.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(52.dp).tapFeedback()
                    ) {
                        if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Text("Send verification code")
                    }
                } else {
                    Text("Enter the code sent to ${state.phoneNumber}.", modifier = Modifier.padding(top = 12.dp))
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.filter(Char::isDigit).take(8) },
                        label = { Text("Verification code") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    Button(
                        onClick = { viewModel.verifyPhoneCode(code) },
                        enabled = !state.busy && code.length >= 4,
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(52.dp).tapFeedback()
                    ) {
                        if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Text("Verify and continue")
                    }
                }
                TextButton(onClick = { phoneMode = false; viewModel.clearError() }, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) {
                    Text("Back to sign-in options")
                }
            }

            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}

@Composable
fun ProfileFormScreen(
    user: FirebaseUser,
    profile: UserProfile?,
    state: AuthUiState,
    viewModel: AuthViewModel,
    onBack: (() -> Unit)? = null,
    onContinueWithoutCloudProfile: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var displayName by remember(profile?.uid) { mutableStateOf(profile?.displayName ?: user.displayName.orEmpty()) }
    var username by remember(profile?.uid) { mutableStateOf(profile?.username.orEmpty()) }
    var bio by remember(profile?.uid) { mutableStateOf(profile?.bio.orEmpty()) }
    var avatarBase64 by remember(profile?.uid) { mutableStateOf(profile?.avatarBase64) }
    var bannerBase64 by remember(profile?.uid) { mutableStateOf(profile?.bannerBase64) }
    var usernameAvailable by remember(profile?.uid) { mutableStateOf<Boolean?>(null) }
    var usernameCheckError by remember(profile?.uid) { mutableStateOf<String?>(null) }
    var availabilityCheckAttempt by remember(profile?.uid) { mutableStateOf(0) }
    var checkingUsername by remember { mutableStateOf(false) }
    var avatarError by remember { mutableStateOf<String?>(null) }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    avatarBase64 = compressAvatar(context, uri)
                    avatarError = null
                } catch (exception: Exception) {
                    avatarError = exception.message ?: "Could not read that image."
                }
            }
        }
    }
    val bannerPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            try { bannerBase64 = compressAvatar(context, uri); avatarError = null }
            catch (exception: Exception) { avatarError = exception.message ?: "Could not read that banner image." }
        }
    }

    LaunchedEffect(username, profile?.username, user.uid, availabilityCheckAttempt) {
        val normalized = username.trim().lowercase(Locale.ROOT)
        usernameAvailable = null
        usernameCheckError = null
        if (!isValidUsername(normalized)) {
            checkingUsername = false
            return@LaunchedEffect
        }
        delay(350)
        checkingUsername = true
        try {
            usernameAvailable = viewModel.isUsernameAvailable(normalized)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            usernameCheckError = viewModel.usernameAvailabilityError(exception)
        } finally {
            checkingUsername = false
        }
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (onBack != null) {
                Box(Modifier.fillMaxWidth()) {
                    IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart).tapFeedback()) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                    Text("Edit profile", modifier = Modifier.align(Alignment.Center), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            } else {
                Text("Set up your profile", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Choose how other MirrorWalk users will see you.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(18.dp))
            ProfileAvatar(
                displayName = displayName.ifBlank { user.displayName.orEmpty() },
                avatarUrl = user.photoUrl?.toString(),
                avatarBase64 = avatarBase64,
                modifier = Modifier.size(104.dp)
            )
            TextButton(onClick = { avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) {
                Icon(Icons.Default.CameraAlt, contentDescription = null)
                Text("Choose avatar")
            }
            Text("Images are compressed and stored in your profile document.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            avatarError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            TextButton(onClick = { bannerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) {
                Icon(Icons.Default.CameraAlt, contentDescription = null)
                Text(if (bannerBase64 == null) "Choose banner photo" else "Change banner photo")
            }
            Text("Optional · cropped to fit your profile cover", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it.take(50) },
                label = { Text("Display name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp)
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it.lowercase(Locale.ROOT).filter { char -> char.isLetterOrDigit() || char == '_' }.take(20) },
                label = { Text("Unique username") },
                prefix = { Text("@") },
                supportingText = {
                    when {
                        username.length < 3 -> Text("Use 3–20 letters, numbers, or underscores.")
                        checkingUsername -> Text("Checking availability…")
                        usernameCheckError != null -> Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                usernameCheckError.orEmpty(),
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { availabilityCheckAttempt++ }, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) { Text("Retry") }
                        }
                        usernameAvailable == true -> Text("Username is available.", color = MaterialTheme.colorScheme.secondary)
                        usernameAvailable == false -> Text("That username is already taken.", color = MaterialTheme.colorScheme.error)
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
            )
            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it.take(160) },
                label = { Text("Short bio") },
                supportingText = { Text("${bio.length}/160") },
                minLines = 3,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
            )

            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp)) }
            Button(
                onClick = { viewModel.saveProfile(displayName, username, bio, avatarBase64, bannerBase64) },
                // The pre-check improves feedback, but the save transaction is the
                // authoritative uniqueness check. Allow it after a network/read error.
                enabled = !state.busy && !checkingUsername &&
                    (usernameAvailable == true || usernameCheckError != null) &&
                    displayName.isNotBlank() && isValidUsername(username.trim().lowercase(Locale.ROOT)),
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp).height(54.dp).tapFeedback()
            ) {
                if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text(if (profile == null) "Finish profile" else "Save changes", fontWeight = FontWeight.Bold)
            }
            if (usernameCheckError != null) {
                Text(
                    "You can still try saving. The cloud transaction will verify and reserve the username before it writes your profile.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
            }
            if (onContinueWithoutCloudProfile != null && (usernameCheckError != null || state.error != null)) {
                OutlinedButton(
                    onClick = onContinueWithoutCloudProfile,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(50.dp).tapFeedback(),
                    colors = mirrorOutlinedButtonColors()
                ) {
                    Text("Continue to run tracker")
                }
                Text(
                    "Your Firebase account stays signed in. Profile setup and social features remain pending until Firestore is reachable; no username or profile is created offline.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
            }
        }
    }
}

@Composable
fun ProfileAvatar(
    displayName: String,
    avatarUrl: String?,
    avatarBase64: String?,
    modifier: Modifier = Modifier
) {
    val bitmap = remember(avatarBase64) {
        avatarBase64?.let { encoded ->
            runCatching {
                val bytes = Base64.decode(encoded, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(
        modifier = modifier.clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        when {
            bitmap != null -> Image(bitmap, contentDescription = "Profile avatar", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            !avatarUrl.isNullOrBlank() -> AsyncImage(model = avatarUrl, contentDescription = "Profile avatar", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else -> Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.AccountCircle, contentDescription = "Profile avatar", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.fillMaxSize())
                Text(displayName.trim().take(1).uppercase().ifBlank { "?" }, color = MaterialTheme.colorScheme.background, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private suspend fun compressAvatar(context: Context, uri: android.net.Uri): String = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val sourceBytes = try {
        resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("The photo provider returned no readable image stream.")
    } catch (exception: Exception) {
        throw IllegalArgumentException("Could not read the selected photo (${uri.scheme ?: "unknown"} source). Choose it again from Photos or Files.", exception)
    }
    require(sourceBytes.isNotEmpty()) { "The selected photo is empty. Choose another image." }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(sourceBytes, 0, sourceBytes.size, bounds)
    val bitmap = if (android.os.Build.VERSION.SDK_INT >= 28) {
        runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val largest = maxOf(info.size.width, info.size.height)
                if (largest > MAX_AVATAR_DIMENSION) {
                    val scale = MAX_AVATAR_DIMENSION.toFloat() / largest
                    decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                }
                decoder.isMutableRequired = true
            }
        }.getOrElse {
            decodeSampledBitmap(sourceBytes, bounds)
                ?: throw IllegalArgumentException("This photo format could not be decoded. Choose a JPG, PNG, or WebP image.", it)
        }
    } else decodeSampledBitmap(sourceBytes, bounds)
        ?: error("This photo format could not be decoded. Choose a JPG, PNG, or WebP image.")
    val scaled = if (maxOf(bitmap.width, bitmap.height) > MAX_AVATAR_DIMENSION) {
        val factor = MAX_AVATAR_DIMENSION.toFloat() / maxOf(bitmap.width, bitmap.height)
        Bitmap.createScaledBitmap(bitmap, (bitmap.width * factor).toInt().coerceAtLeast(1), (bitmap.height * factor).toInt().coerceAtLeast(1), true)
    } else bitmap
    val bytes = ByteArrayOutputStream().use { output ->
        var quality = 82
        do {
            output.reset()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, output)
            quality -= 8
        } while (output.size() > MAX_AVATAR_BYTES && quality >= 34)
        output.toByteArray()
    }
    if (scaled !== bitmap) scaled.recycle()
    bitmap.recycle()
    if (bytes.size > MAX_AVATAR_BYTES) error("Choose a smaller image file.")
    Base64.encodeToString(bytes, Base64.NO_WRAP)
}

private fun decodeSampledBitmap(bytes: ByteArray, bounds: BitmapFactory.Options): Bitmap? {
    val largestSide = maxOf(bounds.outWidth, bounds.outHeight)
    require(largestSide > 0) { "The selected file is not a supported image." }
    var sampleSize = 1
    while (largestSide / sampleSize > MAX_AVATAR_DIMENSION * 2) sampleSize *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    })
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val MAX_AVATAR_DIMENSION = 512
private const val MAX_AVATAR_BYTES = 64 * 1024
