package com.mirrorwalk.auth

import android.app.Activity
import android.app.Application
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.mirrorwalk.R
import com.mirrorwalk.data.SocialCollections
import com.mirrorwalk.data.UserProfile
import com.mirrorwalk.data.isValidUsername
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale
import java.util.concurrent.TimeUnit

data class AuthUiState(
    val user: FirebaseUser? = null,
    val profile: UserProfile? = null,
    val checkingSession: Boolean = true,
    val checkingProfile: Boolean = false,
    /** True when this signed-in account chose to use local run tracking while cloud profile setup is unavailable. */
    val profileSetupDeferred: Boolean = false,
    val busy: Boolean = false,
    val verificationId: String? = null,
    val phoneNumber: String? = null,
    val error: String? = null
)

class AuthViewModel(application: Application) : AndroidViewModel(application) {
    private val auth = FirebaseAuth.getInstance()
    // The Firebase Console screenshot shows a named database "default". This is
    // distinct from Firestore's special "(default)" database used by getInstance().
    private val firestore = FirebaseFirestore.getInstance(FIRESTORE_DATABASE_ID)
    private val preferences = application.getSharedPreferences("mirrorwalk_account", 0)
    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val user = firebaseAuth.currentUser
        val profileSetupDeferred = user?.let { preferences.getBoolean(deferredProfileKey(it.uid), false) } ?: false
        _uiState.value = AuthUiState(
            user = user,
            checkingSession = false,
            checkingProfile = user != null && !profileSetupDeferred,
            profileSetupDeferred = profileSetupDeferred
        )
        if (user != null) loadProfile(user.uid)
    }

    init {
        auth.addAuthStateListener(authListener)
    }

    fun signInWithGoogle(activity: Activity) {
        viewModelScope.launch {
            setBusy(true)
            try {
                val serverClientId = activity.getString(R.string.default_web_client_id)
                val credentialManager = CredentialManager.create(activity)
                val authorizedRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(
                        GetGoogleIdOption.Builder()
                            .setServerClientId(serverClientId)
                            .setFilterByAuthorizedAccounts(true)
                            .setAutoSelectEnabled(false)
                            .build()
                    )
                    .build()
                val anyAccountRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(
                        GetGoogleIdOption.Builder()
                            .setServerClientId(serverClientId)
                            .setFilterByAuthorizedAccounts(false)
                            .setAutoSelectEnabled(false)
                            .build()
                    )
                    .build()
                val explicitButtonRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(GetSignInWithGoogleOption.Builder(serverClientId).build())
                    .build()

                val result = try {
                    credentialManager.getCredential(activity, authorizedRequest)
                } catch (_: NoCredentialException) {
                    try {
                        credentialManager.getCredential(activity, anyAccountRequest)
                    } catch (_: NoCredentialException) {
                        // Some device accounts need the explicit Sign in with Google
                        // flow, for example when they require reauthentication.
                        credentialManager.getCredential(activity, explicitButtonRequest)
                    }
                }
                val credential = result.credential as? CustomCredential
                    ?: error("Google sign-in returned an unsupported credential.")
                if (credential.type != TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    error("Google sign-in returned an unsupported credential.")
                }
                val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val firebaseCredential = GoogleAuthProvider.getCredential(token, null)
                auth.signInWithCredential(firebaseCredential).await()
                _uiState.value = _uiState.value.copy(busy = false, error = null)
            } catch (exception: NoCredentialException) {
                Log.e(AUTH_TAG, "Credential Manager returned no Google account from either sign-in flow", exception)
                setError(
                    "Google returned no selectable account (NO_CREDENTIAL). Open Play Store, confirm this account is signed in, " +
                        "and update Google Play services. If this is a school/work account, try a personal Google account " +
                        "or ask its administrator about app sign-in. You can also use phone number sign-in."
                )
            } catch (exception: Exception) {
                Log.e(AUTH_TAG, "Google sign-in failed", exception)
                setError(exception.message ?: "Google sign-in failed.")
            }
        }
    }

    fun sendPhoneCode(activity: Activity, phoneNumber: String) {
        val normalizedPhone = phoneNumber.trim()
        if (!normalizedPhone.startsWith("+") || normalizedPhone.count(Char::isDigit) < 8) {
            setError("Enter the phone number with its country code, such as +1…")
            return
        }
        _uiState.value = _uiState.value.copy(busy = true, error = null, verificationId = null)
        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                signInWithPhoneCredential(credential)
            }

            override fun onVerificationFailed(exception: FirebaseException) {
                setError(exception.message ?: "Phone verification failed.")
            }

            override fun onCodeSent(verificationId: String, token: PhoneAuthProvider.ForceResendingToken) {
                _uiState.value = _uiState.value.copy(
                    busy = false,
                    verificationId = verificationId,
                    phoneNumber = normalizedPhone,
                    error = null
                )
            }
        }
        val options = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(normalizedPhone)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)
            .build()
        PhoneAuthProvider.verifyPhoneNumber(options)
    }

    fun verifyPhoneCode(code: String) {
        val verificationId = _uiState.value.verificationId
        if (verificationId == null) {
            setError("Request a verification code first.")
            return
        }
        if (code.length !in 4..8) {
            setError("Enter the verification code.")
            return
        }
        signInWithPhoneCredential(PhoneAuthProvider.getCredential(verificationId, code.trim()))
    }

    private fun signInWithPhoneCredential(credential: PhoneAuthCredential) {
        viewModelScope.launch {
            setBusy(true)
            try {
                auth.signInWithCredential(credential).await()
                _uiState.value = _uiState.value.copy(busy = false, error = null)
            } catch (exception: FirebaseAuthInvalidCredentialsException) {
                setError("That verification code is invalid or expired.")
            } catch (exception: Exception) {
                setError(exception.message ?: "Phone sign-in failed.")
            }
        }
    }

    suspend fun isUsernameAvailable(username: String): Boolean {
        val normalized = username.trim().lowercase(Locale.ROOT)
        if (!isValidUsername(normalized)) return false
        val uid = auth.currentUser?.uid ?: return false
        // Username availability must be checked against the server, never a stale local cache.
        val reservation = firestore.collection(SocialCollections.USERNAMES)
            .document(normalized)
            .get(Source.SERVER)
            .await()
        return !reservation.exists() || reservation.getString("uid") == uid
    }

    fun usernameAvailabilityError(exception: Throwable): String = firestoreErrorMessage(
        exception = exception,
        fallback = "Could not check username. Check your connection and retry."
    )

    fun saveProfile(displayName: String, username: String, bio: String, avatarBase64: String?, bannerBase64: String? = null) {
        val user = auth.currentUser ?: run {
            setError("Sign in again to save your profile.")
            return
        }
        val normalizedUsername = username.trim().lowercase(Locale.ROOT)
        val normalizedName = displayName.trim()
        val normalizedBio = bio.trim()
        if (normalizedName.isEmpty() || normalizedName.length > 50) {
            setError("Display name must be between 1 and 50 characters.")
            return
        }
        if (!isValidUsername(normalizedUsername)) {
            setError("Username must be 3–20 characters using letters, numbers, or underscores.")
            return
        }
        if (normalizedBio.length > 160) {
            setError("Bio must be 160 characters or fewer.")
            return
        }
        if (avatarBase64 != null && avatarBase64.length > MAX_AVATAR_BASE64_LENGTH) {
            setError("Choose a smaller avatar image.")
            return
        }
        if (bannerBase64 != null && bannerBase64.length > MAX_AVATAR_BASE64_LENGTH) {
            setError("Choose a smaller banner image.")
            return
        }

        viewModelScope.launch {
            setBusy(true)
            try {
                val userRef = firestore.collection(SocialCollections.USERS).document(user.uid)
                val usernameRef = firestore.collection(SocialCollections.USERNAMES).document(normalizedUsername)
                firestore.runTransaction { transaction ->
                    val existingProfile = transaction.get(userRef)
                    val oldUsername = existingProfile.getString("username")
                    val usernameReservation = transaction.get(usernameRef)
                    val oldUsernameRef = oldUsername?.takeIf { it != normalizedUsername }
                        ?.let { firestore.collection(SocialCollections.USERNAMES).document(it) }
                    val oldReservation = if (oldUsernameRef != null) transaction.get(oldUsernameRef) else null

                    if (usernameReservation.exists() && usernameReservation.getString("uid") != user.uid) {
                        error("USERNAME_TAKEN")
                    }

                    if (!usernameReservation.exists()) {
                        transaction.set(usernameRef, mapOf("uid" to user.uid))
                    }
                    if (oldUsernameRef != null && oldReservation?.getString("uid") == user.uid) {
                        transaction.delete(oldUsernameRef)
                    }

                    val profileData = mutableMapOf<String, Any?>(
                        "uid" to user.uid,
                        "displayName" to normalizedName,
                        "username" to normalizedUsername,
                        "bio" to normalizedBio,
                        "avatarUrl" to user.photoUrl?.toString(),
                        "avatarBase64" to avatarBase64,
                        "bannerBase64" to bannerBase64,
                        // Counter fields are owned by the post/follow transactions, never by this form.
                        // Preserve current values; older profiles are migrated to zero on their next save.
                        "activityCount" to (existingProfile.getLong("activityCount") ?: 0L),
                        "lastActivityPostId" to existingProfile.getString("lastActivityPostId"),
                        "followerCount" to (existingProfile.getLong("followerCount") ?: 0L),
                        "followingCount" to (existingProfile.getLong("followingCount") ?: 0L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    profileData["createdAt"] = existingProfile.get("createdAt") ?: FieldValue.serverTimestamp()
                    com.mirrorwalk.ui.indexProfile(transaction, existingProfile, normalizedUsername, normalizedName)
                    listOf("isPrivate", "privacyVersion", "approvedSource").forEach { field ->
                        existingProfile.get(field)?.let { profileData[field] = it }
                    }
                    transaction.set(userRef, profileData)
                    transaction.set(com.mirrorwalk.data.discovery(user.uid),
                        com.mirrorwalk.data.discoveryFields(profileData))
                    null
                }.await()
                val savedProfile = userRef.get().await().toObject(UserProfile::class.java)
                _uiState.value = _uiState.value.copy(
                    profile = savedProfile,
                    checkingProfile = false,
                    profileSetupDeferred = false,
                    busy = false,
                    error = null
                )
                preferences.edit().remove(deferredProfileKey(user.uid)).apply()
            } catch (exception: Exception) {
                val message = if (exception.message?.contains("USERNAME_TAKEN") == true) {
                    "That username is already taken. Choose another one."
                } else {
                    firestoreErrorMessage(exception, "Could not save your profile. Check your connection and try again.")
                }
                setError(message)
            }
        }
    }

    fun signOut() {
        auth.signOut()
    }

    /**
     * Keep the real Firebase-authenticated session usable for local run tracking when
     * Firestore cannot be reached. No profile or username is fabricated or written.
     */
    fun continueWithoutCloudProfile() {
        val uid = auth.currentUser?.uid ?: run {
            setError("Sign in again before continuing.")
            return
        }
        preferences.edit().putBoolean(deferredProfileKey(uid), true).apply()
        _uiState.value = _uiState.value.copy(
            profileSetupDeferred = true,
            checkingProfile = false,
            error = null
        )
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }

    fun refreshProfile() {
        auth.currentUser?.uid?.let(::loadProfile)
    }

    private fun loadProfile(uid: String) {
        viewModelScope.launch {
            try {
                val snapshot = firestore.collection(SocialCollections.USERS).document(uid).get().await()
                val profile = snapshot.toObject(UserProfile::class.java)
                if (auth.currentUser?.uid != uid) return@launch
                if (profile != null) preferences.edit().remove(deferredProfileKey(uid)).apply()
                _uiState.value = _uiState.value.copy(
                    profile = profile,
                    checkingProfile = false,
                    profileSetupDeferred = if (profile != null) false else _uiState.value.profileSetupDeferred,
                    error = if (profile != null) null else _uiState.value.error
                )
            } catch (exception: Exception) {
                if (auth.currentUser?.uid != uid) return@launch
                val currentState = _uiState.value
                val message = firestoreErrorMessage(exception, "Could not load your cloud profile.")
                _uiState.value = _uiState.value.copy(
                    checkingProfile = false,
                    error = if (currentState.profileSetupDeferred) null else message
                )
            }
        }
    }

    private fun firestoreErrorMessage(exception: Throwable, fallback: String): String {
        val firestoreException = exception as? FirebaseFirestoreException
        val exceptionMessage = exception.message.orEmpty()
        val configuredProjectId = FirebaseApp.getInstance().options.projectId
        val code = firestoreException?.code?.name ?: "UNKNOWN"
        val detail = (firestoreException?.message ?: exception.message ?: fallback)
            .replace('\n', ' ')
            .take(180)
        Log.e(TAG, "Firestore request failed: project=$configuredProjectId database=$FIRESTORE_DATABASE_ID code=$code detail=$detail", exception)
        val isOffline = firestoreException?.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
            exceptionMessage.contains("client is offline", ignoreCase = true)
        return when {
            firestoreException?.code == FirebaseFirestoreException.Code.NOT_FOUND ->
                "Firestore returned NOT_FOUND for project '$configuredProjectId' database '$FIRESTORE_DATABASE_ID'. Details: $detail"
            exceptionMessage.contains("database $FIRESTORE_DATABASE_ID does not exist", ignoreCase = true) ->
                "The Firestore database '$FIRESTORE_DATABASE_ID' is missing from project '$configuredProjectId'."
            firestoreException?.code == FirebaseFirestoreException.Code.UNIMPLEMENTED ->
                "Cloud Firestore is not enabled for project '$configuredProjectId'."
            firestoreException?.code == FirebaseFirestoreException.Code.FAILED_PRECONDITION &&
                exceptionMessage.contains("database", ignoreCase = true) ->
                "The Firestore database configuration is incomplete. Verify database '$FIRESTORE_DATABASE_ID' in project '$configuredProjectId'."
            isOffline -> "Firestore is unreachable for project '$configuredProjectId' using database '$FIRESTORE_DATABASE_ID' (code $code). Details: $detail"
            firestoreException?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Firestore denied this request. Check that the signed-in Firestore rules are deployed."
            firestoreException?.code == FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                "Your sign-in session expired. Sign in again and retry."
            else -> exception.message ?: fallback
        }
    }

    private fun setBusy(busy: Boolean) {
        _uiState.value = _uiState.value.copy(busy = busy, error = null)
    }

    private fun setError(message: String) {
        _uiState.value = _uiState.value.copy(busy = false, error = message)
    }

    override fun onCleared() {
        auth.removeAuthStateListener(authListener)
        super.onCleared()
    }

    private companion object {
        const val TAG = "MirrorWalkFirestore"
        const val AUTH_TAG = "MirrorWalkAuth"
        const val FIRESTORE_DATABASE_ID = "default"
        const val MAX_AVATAR_BASE64_LENGTH = 90_000
    }

    private fun deferredProfileKey(uid: String) = "profile_setup_deferred_$uid"
}
