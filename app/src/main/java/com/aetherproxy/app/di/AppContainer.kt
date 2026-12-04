package com.aetherproxy.app.di

import android.content.Context
import com.aetherproxy.app.data.net.LatencyTester
import com.aetherproxy.app.data.net.SubscriptionFetcher
import com.aetherproxy.app.data.repo.ProfileRepository
import com.aetherproxy.app.data.repo.SubscriptionRepository
import com.aetherproxy.app.data.store.AppStore
import com.aetherproxy.app.parser.SubscriptionParser
import com.aetherproxy.app.service.VpnController

class AppContainer(context: Context) {
    val appContext = context.applicationContext
    val store = AppStore()
    val subscriptionRepository = SubscriptionRepository(
        store = store,
        fetcher = SubscriptionFetcher(),
        parser = SubscriptionParser()
    )
    val profileRepository = ProfileRepository(
        store = store,
        latencyTester = LatencyTester()
    )
    val vpnController = VpnController(appContext)
    val postUpdatePipeline = com.aetherproxy.app.data.repo.PostUpdatePipeline(store, profileRepository)
    val pendingImport = kotlinx.coroutines.flow.MutableStateFlow<com.aetherproxy.app.data.model.ImportRequest?>(null)
}
