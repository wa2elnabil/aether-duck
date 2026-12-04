package com.aetherproxy.app.data.model

/** Pure helpers that decide which profiles each cleanup action would remove. */
object ProfileCleanup {

    fun isInvalid(p: ProxyProfile): Boolean {
        if (p.server.isBlank() || p.port !in 1..65535) return true
        return when (p.protocol) {
            ProxyProtocol.VLESS -> p.uuid.isNullOrBlank()
            ProxyProtocol.TROJAN -> p.password.isNullOrBlank()
            ProxyProtocol.SHADOWSOCKS -> p.password.isNullOrBlank() || p.method.isNullOrBlank()
            ProxyProtocol.HYSTERIA2 -> p.password.isNullOrBlank()
        }
    }

    fun invalidIds(profiles: List<ProxyProfile>): Set<String> =
        profiles.filter(::isInvalid).map { it.id }.toSet()

    /** Same server, port, protocol and credential; keeps the fastest (else first) copy. */
    fun duplicateIds(profiles: List<ProxyProfile>): Set<String> {
        val remove = mutableSetOf<String>()
        profiles.groupBy(ProfileFingerprint::of).values.filter { it.size > 1 }.forEach { group ->
            val keep = group.minWithOrNull(
                compareBy<ProxyProfile>(
                    { it.lastHttpLatencyMs ?: Long.MAX_VALUE },
                    { it.lastTcpLatencyMs ?: Long.MAX_VALUE },
                    { it.sortOrder }
                )
            )
            group.filter { it.id != keep?.id }.forEach { remove += it.id }
        }
        return remove
    }

    /** Proxy failed in at least two distinct test rounds; one timeout is not enough. */
    fun unavailableIds(profiles: List<ProxyProfile>): Set<String> =
        profiles.filter {
            it.lastProxyTestedAt != null && it.lastHttpLatencyMs == null && it.consecutiveProxyFailures >= 2
        }.map { it.id }.toSet()
}
