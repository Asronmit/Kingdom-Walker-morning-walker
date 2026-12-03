package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.AppCheckProviderFactory
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

/**
 * Installs Firebase App Check using Play Integrity in release builds and the Debug provider
 * (loaded reflectively from debugImplementation) in debug builds so release APKs contain no
 * debug attestation bytecode.
 */
object AppCheckInitializer {
    private const val TAG = "AppCheckInit"

    fun install(context: Context) {
        runCatching {
            val appContext = context.applicationContext
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                Log.w(TAG, "FirebaseApp is not configured (missing app/google-services.json); skipping App Check.")
                return
            }
            if (BuildConfig.DEBUG) {
                val configuredDebugToken = runCatching {
                    System.getProperty("firebase.appcheck.debug.secret")
                }.getOrNull()?.takeIf { it.isNotBlank() }
                if (configuredDebugToken != null) {
                    val factory = loadDebugProviderFactoryOrFallback()
                    Firebase.appCheck.installAppCheckProviderFactory(factory)
                    Log.i(TAG, "Firebase App Check debug provider installed")
                } else {
                    Log.i(TAG, "Debug build without registered App Check debug token; skipping App Check provider installation so Auth/Firestore work cleanly.")
                }
            } else {
                val factory = PlayIntegrityAppCheckProviderFactory.getInstance()
                Firebase.appCheck.installAppCheckProviderFactory(factory)
                Log.i(TAG, "Firebase App Check installed (PlayIntegrityAppCheckProviderFactory)")
            }
        }.onFailure { err ->
            Log.w(TAG, "Firebase App Check initialization skipped: ${err.message}")
        }
    }

    private fun loadDebugProviderFactoryOrFallback(): AppCheckProviderFactory {
        return runCatching {
            val clazz = Class.forName("com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory")
            val method = clazz.getMethod("getInstance")
            method.invoke(null) as AppCheckProviderFactory
        }.getOrElse {
            PlayIntegrityAppCheckProviderFactory.getInstance()
        }
    }
}
