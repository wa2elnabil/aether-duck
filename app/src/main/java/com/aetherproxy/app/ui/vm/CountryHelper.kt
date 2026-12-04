package com.aetherproxy.app.ui.vm

import android.content.Context
import com.aetherproxy.app.data.net.CountryResolver
import com.aetherproxy.app.data.store.AppStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/**
 * Offline country detection for profiles (hostname → IP → bundled geo table).
 */
class CountryHelper(
    private val store: AppStore,
    private val appContext: Context
) {
    suspend fun watchAndDetect() {
        store.profiles
            .map { list -> list.count { it.countryCode == null } }
            .distinctUntilChanged()
            .filter { it > 0 }
            .collectLatest {
                delay(800)
                detectPending()
            }
    }

    suspend fun detectPending() {
        val pending = store.profiles.value.filter { it.countryCode == null }
        if (pending.isEmpty()) return
        val result = runCatching {
            CountryResolver(appContext).resolve(pending)
        }.getOrNull() ?: return
        store.setCountries(result)
    }

    fun clearAndRequestRedetect() {
        store.clearCountries()
    }
}
