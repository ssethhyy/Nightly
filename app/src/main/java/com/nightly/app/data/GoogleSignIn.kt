package com.nightly.app.data

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.nightly.app.BuildConfig
import java.security.MessageDigest
import java.security.SecureRandom

sealed interface GoogleSignInResult {
    data class Success(val idToken: String, val nonce: String) : GoogleSignInResult
    data object Cancelled : GoogleSignInResult
    data class Failed(val message: String) : GoogleSignInResult
}

object GoogleSignIn {
    /** @param context has to be an activity, because Google's sheet is shown on top of it */
    suspend fun request(context: Context): GoogleSignInResult {
        if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isBlank()) {
            return GoogleSignInResult.Failed("GOOGLE_WEB_CLIENT_ID is missing in local.properties. See SETUP.md.")
        }
        // Google gets the hash and Supabase the original, which proves the token was made for this attempt.
        val nonce = ByteArray(32).also(SecureRandom()::nextBytes).toHex()
        val hashed = MessageDigest.getInstance("SHA-256").digest(nonce.toByteArray()).toHex()
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).setNonce(hashed).build()
        return try {
            val credential = CredentialManager.create(context)
                .getCredential(context, GetCredentialRequest(listOf(option)))
                .credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                GoogleSignInResult.Success(GoogleIdTokenCredential.createFrom(credential.data).idToken, nonce)
            } else {
                GoogleSignInResult.Failed("Google returned something unexpected. Try again.")
            }
        } catch (e: GetCredentialCancellationException) {
            GoogleSignInResult.Cancelled
        } catch (e: NoCredentialException) {
            GoogleSignInResult.Failed("Add a Google account to this phone first.")
        } catch (e: GoogleIdTokenParsingException) {
            GoogleSignInResult.Failed("Google returned something unexpected. Try again.")
        } catch (e: GetCredentialException) {
            GoogleSignInResult.Failed("Google sign-in did not work. Check the Google setup steps in SETUP.md.")
        }
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
