package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.firestoreSettings

private const val TAG = "FirestoreProvider"

/**
 * Single centralized Firebase Firestore initializer.
 * Reuses one configured [FirebaseFirestore] instance across the app and disables
 * on-disk persistent caching (using memory-only cache) so stalled local disk cache
 * queues or locks cannot block writes on mobile.
 */
object FirestoreProvider {

    @Volatile
    private var db: FirebaseFirestore? = null

    fun getInstance(context: Context): FirebaseFirestore {
        db?.let { return it }
        return synchronized(this) {
            db?.let { return@synchronized it }

            val appContext = context.applicationContext
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }

            val databaseId = appContext.getString(R.string.firestore_database_id)
            val instance = FirebaseFirestore.getInstance(databaseId)

            runCatching {
                // Use memory-only cache instead of persistent disk/SQLite offline cache.
                // Note: experimentalForceLongPolling is a Web-SDK-only option; Android uses native gRPC.
                instance.firestoreSettings = firestoreSettings {
                    setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                }
            }.onFailure { err ->
                Log.w(TAG, "Firestore settings could not be applied; reusing existing instance.", err)
            }

            db = instance
            instance
        }
    }
}
