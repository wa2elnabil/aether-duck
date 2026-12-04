package com.aetherproxy.app.ui.vm

import com.aetherproxy.app.data.repo.PostUpdatePipeline
import com.aetherproxy.app.data.store.AppStore
import com.aetherproxy.app.service.VpnController
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Runs the optional post-subscription-update pipeline (test / remove dead / sort).
 */
class PostUpdateHelper(
    private val store: AppStore,
    private val pipeline: PostUpdatePipeline,
    private val vpnController: VpnController,
    private val progress: MutableStateFlow<String?>
) {
    @Volatile
    var busy: Boolean = false
        private set

    suspend fun run(subscriptionId: String): String? {
        val settings = store.settings.value
        if (!settings.postUpdateTest) return null
        busy = true
        return try {
            val protectedId = store.selectedProfile()?.id
                .takeIf { vpnController.status.value.isActive }
            val summary = pipeline.run(subscriptionId, settings, protectedId) {
                progress.value = it
            }
            if (summary != null) {
                "Tested ${summary.tested} • ${summary.reachable} reachable" +
                    if (summary.removed > 0) " • removed ${summary.removed} dead" else ""
            } else {
                null
            }
        } finally {
            progress.value = null
            busy = false
        }
    }
}
