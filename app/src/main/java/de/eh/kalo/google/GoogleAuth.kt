package de.eh.kalo.google

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import de.eh.kalo.data.AppPrefs
import de.eh.kalo.data.CalendarInfo
import java.util.concurrent.TimeUnit

/**
 * Anmeldung für Weg 1 (direkte Google-Kalender-API).
 *
 * Läuft über die Google Play-Dienste: Der Nutzer wählt sein Google-Konto aus und bestätigt einmalig,
 * dass die App auf seinen Kalender zugreifen darf. Das Passwort sieht die App dabei nie, sie bekommt
 * nur kurzlebige Zugriffstoken, die die Play-Dienste bei Bedarf still erneuern.
 */
object GoogleAuth {
    private val scopes = listOf(Scope("https://www.googleapis.com/auth/calendar"))

    sealed interface Outcome {
        data class Token(val accessToken: String) : Outcome
        /** Nutzer muss etwas bestätigen (Konto wählen, Zugriff erlauben) – nur aus einer Activity möglich. */
        data class NeedsUser(val intent: PendingIntent) : Outcome
        data class Failed(val message: String) : Outcome
    }

    private fun request(context: Context): AuthorizationRequest {
        val b = AuthorizationRequest.Builder().setRequestedScopes(scopes)
        AppPrefs.googleAccount(context)?.let { b.setAccount(Account(it, CalendarInfo.GOOGLE_ACCOUNT_TYPE)) }
        return b.build()
    }

    /** Blockierend – nur in Hintergrund-Threads aufrufen. */
    fun authorizeBlocking(context: Context): Outcome = try {
        val result = Tasks.await(
            Identity.getAuthorizationClient(context).authorize(request(context)), 30, TimeUnit.SECONDS,
        )
        toOutcome(result)
    } catch (e: Exception) {
        Outcome.Failed(describe(e))
    }

    fun resultFromIntent(context: Context, data: Intent?): Outcome = try {
        toOutcome(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
    } catch (e: Exception) {
        Outcome.Failed(describe(e))
    }

    private fun toOutcome(result: AuthorizationResult): Outcome {
        val token = result.accessToken
        val pending = result.pendingIntent
        return when {
            result.hasResolution() && pending != null -> Outcome.NeedsUser(pending)
            token != null -> Outcome.Token(token)
            else -> Outcome.Failed("Google hat kein Zugriffstoken geliefert")
        }
    }

    /** Abgelaufenes/ungültiges Token aus dem Zwischenspeicher der Play-Dienste werfen. */
    fun clearTokenBlocking(context: Context, token: String) {
        runCatching {
            Tasks.await(
                Identity.getAuthorizationClient(context).clearToken(ClearTokenRequest.builder().setToken(token).build()),
                10, TimeUnit.SECONDS,
            )
        }
    }

    /** Zugriff bei Google widerrufen (Abmelden). */
    fun revokeBlocking(context: Context) {
        val email = AppPrefs.googleAccount(context) ?: return
        runCatching {
            val req = RevokeAccessRequest.builder()
                .setAccount(Account(email, CalendarInfo.GOOGLE_ACCOUNT_TYPE))
                .setScopes(scopes)
                .build()
            Tasks.await(Identity.getAuthorizationClient(context).revokeAccess(req), 15, TimeUnit.SECONDS)
        }
    }

    private fun describe(e: Exception): String {
        val api = (e as? ApiException) ?: (e.cause as? ApiException)
        return when (api?.statusCode) {
            CommonStatusCodes.DEVELOPER_ERROR ->
                "Die App ist bei Google noch nicht eingerichtet (OAuth-Client fehlt oder SHA-1 passt nicht). " +
                    "Siehe Anleitung GOOGLE_API_SETUP.md."
            CommonStatusCodes.CANCELED -> "Anmeldung abgebrochen"
            CommonStatusCodes.NETWORK_ERROR -> "Keine Internetverbindung"
            CommonStatusCodes.SIGN_IN_REQUIRED -> "Bitte bei Google anmelden"
            null -> e.message ?: e.javaClass.simpleName
            else -> "Google-Fehler ${api.statusCode}: ${CommonStatusCodes.getStatusCodeString(api.statusCode)}"
        }
    }
}
