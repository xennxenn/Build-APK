package com.example.data.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

sealed interface AuthState {
  data object Loading : AuthState
  data object SignedOut : AuthState
  data class SignedIn(val user: FirebaseUser) : AuthState
}

sealed interface SignInOutcome {
  data class Success(val user: FirebaseUser) : SignInOutcome
  data object Cancelled : SignInOutcome
  data class Failure(val message: String) : SignInOutcome
}

object AdminAccessPolicy {
  const val ADMIN_EMAIL = "kuaityo.pro@gmail.com"

  fun isVerifiedAdmin(user: FirebaseUser?): Boolean {
    if (user == null) return false
    return user.email.equals(ADMIN_EMAIL, ignoreCase = true) && user.isEmailVerified
  }
}

class AuthManager(private val appContext: Context) {
  private val firebaseAuth: FirebaseAuth? =
    runCatching {
      if (FirebaseApp.getApps(appContext).isEmpty()) {
        FirebaseApp.initializeApp(appContext)
      }
      if (FirebaseApp.getApps(appContext).isNotEmpty()) Firebase.auth else null
    }.onFailure {
      Log.w(TAG, "FirebaseApp is not configured in this APK build", it)
    }.getOrNull()

  val isFirebaseConfigured: Boolean
    get() = firebaseAuth != null && resolveDefaultWebClientId().isNotBlank()

  val currentUser: FirebaseUser?
    get() = firebaseAuth?.currentUser

  fun currentAuthState(): AuthState =
    firebaseAuth?.currentUser?.let { AuthState.SignedIn(it) } ?: AuthState.SignedOut

  fun observeAuthState(): Flow<AuthState> =
    callbackFlow {
      val auth = firebaseAuth
      if (auth == null) {
        trySend(AuthState.SignedOut)
        awaitClose {}
        return@callbackFlow
      }
      val listener =
        FirebaseAuth.AuthStateListener { a ->
          val user = a.currentUser
          trySend(if (user != null) AuthState.SignedIn(user) else AuthState.SignedOut)
        }
      auth.addAuthStateListener(listener)
      awaitClose { auth.removeAuthStateListener(listener) }
    }

  private fun resolveDefaultWebClientId(): String {
    val resId =
      appContext.resources.getIdentifier("default_web_client_id", "string", appContext.packageName)
    return if (resId != 0) appContext.getString(resId) else ""
  }

  /**
   * Optional bounded silent auto sign-in helper for returning authorized Google accounts.
   */
  suspend fun trySilentSignIn(activityContext: Context): FirebaseUser? {
    val auth = firebaseAuth ?: return null
    auth.currentUser?.let { return it }
    val activity = activityContext.findActivity() ?: return null
    val webClientId = resolveDefaultWebClientId()
    if (webClientId.isBlank()) return null

    return withTimeoutOrNull(4_000L) {
      try {
        val credentialManager = CredentialManager.create(activity)
        val googleIdOption =
          GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(true)
            .build()

        val request =
          GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        val response = credentialManager.getCredential(request = request, context = activity)
        val credential = response.credential
        if (
          credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
          val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
          val firebaseCred = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
          auth.signInWithCredential(firebaseCred).await().user
        } else {
          null
        }
      } catch (e: TimeoutCancellationException) {
        Log.w(TAG, "Silent Google sign-in timed out", e)
        null
      } catch (e: CancellationException) {
        throw e
      } catch (e: NoCredentialException) {
        Log.w(TAG, "No authorized Google credential for silent sign-in", e)
        null
      } catch (e: GetCredentialCancellationException) {
        Log.w(TAG, "Silent Google sign-in cancelled", e)
        null
      } catch (e: GetCredentialException) {
        Log.w(TAG, "Silent Google sign-in unavailable: ${e.type}", e)
        null
      } catch (e: Exception) {
        Log.e(TAG, "Unexpected error in silent Google sign-in", e)
        null
      }
    }
  }

  /**
   * Explicit interactive Google Sign-In triggered by tapping the "Sign in with Google" button.
   */
  suspend fun signInWithGoogle(activityContext: Context): SignInOutcome {
    val auth =
      firebaseAuth
        ?: return SignInOutcome.Failure(
          "APK นี้ยังไม่ได้ฝังไฟล์ตั้งค่า Firebase (google-services.json) กรุณาเพิ่ม Secret ชื่อ GOOGLE_SERVICES_JSON ใน GitHub แล้ว Build ใหม่ หรือกดปุ่มใช้งานในเครื่องด้านล่าง"
        )
    val activity =
      activityContext.findActivity()
        ?: return SignInOutcome.Failure("ไม่พบหน้าต่างสำหรับเข้าสู่ระบบ กรุณาลองใหม่อีกครั้ง")
    val webClientId = resolveDefaultWebClientId()
    if (webClientId.isBlank()) {
      return SignInOutcome.Failure(
        "ยังไม่ได้ตั้งค่า Google Web Client ID ในไฟล์ google-services.json กรุณาตรวจสอบค่า GOOGLE_SERVICES_JSON บน GitHub"
      )
    }

    return try {
      val credentialManager = CredentialManager.create(activity)
      val signInWithGoogleOption =
        GetSignInWithGoogleOption.Builder(webClientId).build()

      val request =
        GetCredentialRequest.Builder()
          .addCredentialOption(signInWithGoogleOption)
          .build()

      val response =
        withTimeout(INTERACTIVE_PICKER_TIMEOUT_MS) {
          credentialManager.getCredential(request = request, context = activity)
        }
      val credential = response.credential
      if (
        credential is CustomCredential &&
          credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
      ) {
        val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
        val firebaseCred = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
        val user =
          withTimeout(FIREBASE_AUTH_TIMEOUT_MS) {
            auth.signInWithCredential(firebaseCred).await().user
          }
        if (user != null) {
          SignInOutcome.Success(user)
        } else {
          SignInOutcome.Failure("เข้าสู่ระบบ Google ไม่สำเร็จ กรุณาลองใหม่")
        }
      } else {
        SignInOutcome.Failure("รูปแบบบัญชี Google ไม่รองรับ กรุณาลองใหม่")
      }
    } catch (e: TimeoutCancellationException) {
      Log.w(TAG, "Google sign-in timed out", e)
      SignInOutcome.Failure(
        "การเชื่อมต่อบัญชี Gmail ใช้เวลานานเกินกำหนด กรุณาลองกดเข้าสู่ระบบอีกครั้ง หรือตรวจสอบบัญชี Google และการเชื่อมต่ออินเทอร์เน็ตในเครื่อง"
      )
    } catch (e: GetCredentialCancellationException) {
      Log.w(TAG, "Sign-in cancelled by user", e)
      SignInOutcome.Cancelled
    } catch (e: NoCredentialException) {
      Log.e(TAG, "No Google account found on device", e)
      SignInOutcome.Failure(
        "ไม่พบบัญชี Google ในเครื่อง กรุณาลงชื่อเข้าใช้บัญชี Gmail ในการตั้งค่าเครื่องก่อนแล้วลองใหม่"
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: GetCredentialException) {
      Log.e(TAG, "Google sign-in failed (${e.type}): ${e.errorMessage}", e)
      SignInOutcome.Failure(
        e.errorMessage?.toString()?.takeIf { it.isNotBlank() }
          ?: "ไม่สามารถเข้าสู่ระบบด้วย Gmail ได้ กรุณาตรวจสอบ Google Play Services และบัญชี Google ในเครื่อง"
      )
    } catch (e: Exception) {
      Log.e(TAG, "Unexpected error during Google sign-in", e)
      SignInOutcome.Failure(e.message ?: "เกิดข้อผิดพลาดระหว่างเข้าสู่ระบบ")
    }
  }

  suspend fun signOut() {
    withContext(NonCancellable) {
      runCatching { firebaseAuth?.signOut() }
      runCatching {
        withTimeoutOrNull(3_000L) {
          CredentialManager.create(appContext).clearCredentialState(ClearCredentialStateRequest())
        }
      }
    }
  }

  private companion object {
    const val TAG = "Auth"
    const val INTERACTIVE_PICKER_TIMEOUT_MS = 30_000L
    const val FIREBASE_AUTH_TIMEOUT_MS = 15_000L
  }
}

tailrec fun Context?.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }
