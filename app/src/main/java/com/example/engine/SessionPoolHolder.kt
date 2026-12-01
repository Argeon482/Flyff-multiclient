package com.example.engine

import android.content.Context

/**
 * Application-scoped singleton holding the persistent 6-slot WebViewSessionPool so both
 * MainActivity (UI/PiP) and SessionKeeperService (background native JS heartbeat pump)
 * share the exact same live WebView instances across minimize & configuration changes.
 */
object SessionPoolHolder {
    @Volatile
    private var instance: WebViewSessionPool? = null

    fun get(context: Context): WebViewSessionPool {
        return instance ?: synchronized(this) {
            instance ?: WebViewSessionPool(context.applicationContext).also { instance = it }
        }
    }
}
