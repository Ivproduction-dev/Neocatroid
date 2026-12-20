package org.catrobat.catroid

import android.content.Context
import android.util.Log
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.firebase.FirebaseApp

object FirebaseAvailability {
    private const val TAG = "FirebaseAvailability"
    private const val DEFAULT_APP_NAME = "[DEFAULT]"

    @Volatile
    var isAvailable: Boolean = false
        private set

    @JvmStatic
    fun initialize(context: Context) {
        if (isAvailable) {
            return
        }
        try {
            val gmsStatus = GoogleApiAvailability.getInstance()
                .isGooglePlayServicesAvailable(context)
            if (gmsStatus != ConnectionResult.SUCCESS) {
                Log.w(TAG, "Google Play Services unavailable ($gmsStatus), Firebase disabled")
                isAvailable = false
                return
            }
            val existingDefault = FirebaseApp.getApps(context)
                .firstOrNull { it.name == DEFAULT_APP_NAME }
            val app = existingDefault ?: FirebaseApp.initializeApp(context)
            isAvailable = app != null
            if (!isAvailable) {
                Log.w(TAG, "Firebase initialization returned no app, telemetry disabled")
            }
        } catch (t: Throwable) {
            isAvailable = false
            Log.w(TAG, "Firebase initialization failed, telemetry disabled", t)
        }
    }
}
