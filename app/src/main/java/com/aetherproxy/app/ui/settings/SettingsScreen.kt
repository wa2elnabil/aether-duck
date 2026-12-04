package com.aetherproxy.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import com.aetherproxy.app.BuildConfig
import com.aetherproxy.app.data.model.PerAppMode
import com.aetherproxy.app.data.model.ThemeMode
import com.aetherproxy.app.data.model.DnsMode
import com.aetherproxy.app.data.model.IntentMode
import com.aetherproxy.app.data.model.VpnSettings
import com.aetherproxy.app.ui.components.ScreenHeader
import com.aetherproxy.app.ui.components.SectionCard
import com.aetherproxy.app.ui.theme.ElectricCyan

@Composable
fun SettingsScreen(
    settings: VpnSettings,
    onUpdate: (VpnSettings) -> Unit,
    onManageApps: () -> Unit,
    onReset: () -> Unit,
    onExportBackup: (android.net.Uri) -> Unit,
    onImportBackup: (android.net.Uri) -> Unit,
    onOpenLogs: () -> Unit,
    onOpenDiagnose: () -> Unit = {},
    onIntentMode: (IntentMode) -> Unit = {}
) {
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) onExportBackup(uri) }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportBackup(uri) }
    var showDnsDialog by remember { mutableStateOf(false) }
    var showDnsModeDialog by remember { mutableStateOf(false) }
    var showMtuDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = "Settings", subtitle = "Tunnel, routing and appearance")
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 4.dp,
                bottom = 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionLabel("VPN & CONNECTION")
                SectionCard {
                    SettingRow(
                        icon = Icons.Rounded.Dns,
                        title = "DNS mode",
                        subtitle = when (settings.dnsMode) {
                            DnsMode.PLAIN -> "Plain DNS"
                            DnsMode.DOH -> "DNS-over-HTTPS (DoH)"
                            DnsMode.DOT -> "DNS-over-TLS (DoT)"
                        },
                        onClick = { showDnsModeDialog = true }
                    )
                    SettingDivider()
                    SettingRow(
                        icon = Icons.Rounded.Dns,
                        title = "DNS server",
                        subtitle = settings.dns,
                        onClick = { showDnsDialog = true }
                    )
                    SettingDivider()
                    SettingRow(
                        icon = Icons.Rounded.Speed,
                        title = "MTU",
                        subtitle = "${settings.mtu} bytes",
                        onClick = { showMtuDialog = true }
                    )
                    SettingDivider()
                    SettingSwitch(
                        icon = Icons.Rounded.NetworkCheck,
                        title = "Tunnel IPv6",
                        subtitle = "Block IPv6 leaks by capturing ::/0",
                        checked = settings.ipv6Enabled,
                        onCheckedChange = { onUpdate(settings.copy(ipv6Enabled = it)) }
                    )
                    SettingDivider()
                    SettingSwitch(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Live notification stats",
                        subtitle = "Update upload and download speeds every few seconds",
                        checked = settings.notificationUpdates,
                        onCheckedChange = { onUpdate(settings.copy(notificationUpdates = it)) }
                    )
                    SettingDivider()
                    SettingSwitch(
                        icon = Icons.Rounded.NetworkCheck,
                        title = "Reconnect on network change",
                        subtitle = "Rebuild the tunnel when you switch between Wi-Fi and mobile data",
                        checked = settings.reconnectOnNetworkChange,
                        onCheckedChange = { onUpdate(settings.copy(reconnectOnNetworkChange = it)) }
                    )
                    SettingDivider()
                    SettingSwitch(
                        icon = Icons.Rounded.Speed,
                        title = "Quality recheck on network change",
                        subtitle = "TCP-test saved candidates and reconnect to the fastest after a network switch",
                        checked = settings.qualityRecheckOnNetworkChange,
                        onCheckedChange = { onUpdate(settings.copy(qualityRecheckOnNetworkChange = it)) }
                    )
                    SettingDivider()
                    SettingSwitch(
                        icon = Icons.Rounded.Refresh,
                        title = "Auto-failover",
                        subtitle = "If the exit path dies while connected, try the next-best candidate",
                        checked = settings.autoFailover,
                        onCheckedChange = { onUpdate(settings.copy(autoFailover = it)) }
                    )
                    SettingDivider()
                    SettingSwitch(
                        icon = Icons.Rounded.Security,
                        title = "Kill switch",
                        subtitle = "When the path is lost, keep the VPN up so traffic cannot leak until you disconnect",
                        checked = settings.killSwitch,
                        onCheckedChange = { onUpdate(settings.copy(killSwitch = it)) }
                    )
                    SettingDivider()
                    SettingSwitch(
                        icon = Icons.Rounded.Language,
                        title = "LAN share (SOCKS)",
                        subtitle = if (settings.lanShare && settings.lanSharePassword.isNotBlank()) {
                            "Port ${settings.lanSharePort} • user: aether • password: ••••••••"
                        } else {
                            "Let other devices on your Wi-Fi use this phone as a SOCKS proxy (password protected)"
                        },
                        checked = settings.lanShare,
                        onCheckedChange = { on ->
                            onUpdate(
                                settings.copy(
                                    lanShare = on,
                                    lanSharePassword = if (on && settings.lanSharePassword.isBlank()) {
                                        java.util.UUID.randomUUID().toString().replace("-", "").take(16)
                                    } else {
                                        settings.lanSharePassword
                                    }
                                )
                            )
                        }
                    )
                    SettingDivider()
                    SettingSwitch(
                        icon = Icons.Rounded.Apps,
                        title = "Deduplicate nodes",
                        subtitle = "Collapse identical servers across subscriptions on update",
                        checked = settings.dedupeAcrossSubscriptions,
                        onCheckedChange = { onUpdate(settings.copy(dedupeAcrossSubscriptions = it)) }
                    )
                    SettingDivider()
                    SettingSwitch(
                        icon = Icons.Rounded.Speed,
                        title = "TLS fragmentation",
                        subtitle = "Split the TLS handshake into pieces to get past filtering (TLS and REALITY nodes only)",
                        checked = settings.tlsFragment,
                        onCheckedChange = { onUpdate(settings.copy(tlsFragment = it)) }
                    )
                }
            }

            item {
                SectionLabel("NETWORK & ROUTING")
                SectionCard {
                    Text(
                        "Biases smart-connect ranking (and some defaults) for what you are doing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IntentMode.values().forEach { mode ->
                            FilterChip(
                                selected = settings.intentMode == mode,
                                onClick = { onIntentMode(mode) },
                                label = {
                                    Text(
                                        mode.name.lowercase().replaceFirstChar { it.titlecase() },
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            )
                        }
                    }
                }
            }

            item {
                SectionLabel("APP ROUTING")
                SectionCard {
                    Text(
                        "Decide which apps go through the VPN. Apps that are not routed through it connect to the internet normally, " +
                            "as if the VPN were off. Aether always keeps itself outside the tunnel so it can reach your servers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PerAppMode.values().forEach { mode ->
                            FilterChip(
                                selected = settings.perAppMode == mode,
                                onClick = { onUpdate(settings.copy(perAppMode = mode)) },
                                label = {
                                    Text(
                                        when (mode) {
                                            PerAppMode.OFF -> "All apps"
                                            PerAppMode.ALLOW -> "Only selected"
                                            PerAppMode.DISALLOW -> "All except"
                                        },
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SettingRow(
                        icon = Icons.Rounded.Apps,
                        title = "Manage apps",
                        subtitle = when (settings.perAppMode) {
                            PerAppMode.OFF -> "Not used"
                            else -> "${settings.perAppPackages.size} selected"
                        },
                        onClick = onManageApps
                    )
                }
            }

            item {
                SectionLabel("APPEARANCE")
                SectionCard {
                    Text("Choose your Aether look", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        when (settings.themeMode) {
                            ThemeMode.AMOLED -> "Pure black surfaces for OLED displays, with restrained indigo and cyan accents."
                            ThemeMode.DARK -> "Deep navy surfaces with softer contrast for comfortable low-light use."
                            ThemeMode.LIGHT -> "A clean, bright interface with cool neutral surfaces."
                            ThemeMode.SYSTEM -> "Automatically follows your Android light or dark appearance."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeMode.values().forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onUpdate(settings.copy(themeMode = mode)) },
                                label = {
                                    Text(
                                        when (mode) {
                                            ThemeMode.AMOLED -> "AMOLED"
                                            ThemeMode.SYSTEM -> "System"
                                            ThemeMode.DARK -> "Dark"
                                            ThemeMode.LIGHT -> "Light"
                                        },
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.secondary,
                            MaterialTheme.colorScheme.tertiary,
                            MaterialTheme.colorScheme.surfaceVariant
                        ).forEach { swatch ->
                            Surface(
                                modifier = Modifier.size(width = 34.dp, height = 7.dp),
                                color = swatch,
                                shape = RoundedCornerShape(50)
                            ) { }
                        }
                        Text("Live preview", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                SectionLabel("ABOUT")
                SectionCard {
                    InfoRow(Icons.Rounded.Info, "Aether Proxy", BuildConfig.VERSION_NAME)
                    SettingDivider()
                    InfoRow(Icons.Rounded.Security, "Xray-core", BuildConfig.XRAY_VERSION)
                    SettingDivider()
                    InfoRow(Icons.Rounded.Language, "IP geolocation", "IP data by DB-IP.com (CC BY 4.0)")
                    SettingDivider()
                    InfoRow(Icons.Rounded.Language, "Licenses", "Open source components")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Profiles and preferences are stored locally with MMKV. Subscription traffic metadata is only read from provider headers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                SectionLabel("SUBSCRIPTIONS & AUTOMATION")
                SectionCard {
                    Text(
                        "Refresh all subscriptions automatically in the background.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Off", 6 to "6 h", 12 to "12 h", 24 to "24 h").forEach { (hours, label) ->
                            FilterChip(
                                selected = settings.autoUpdateHours == hours,
                                onClick = { onUpdate(settings.copy(autoUpdateHours = hours)) },
                                label = { Text(label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SettingSwitch(
                        icon = Icons.Rounded.Speed,
                        title = "Test servers after an update",
                        subtitle = "Check every server of a subscription right after it updates",
                        checked = settings.postUpdateTest,
                        onCheckedChange = { onUpdate(settings.copy(postUpdateTest = it)) }
                    )
                    if (settings.postUpdateTest) {
                        SettingDivider()
                        SettingSwitch(
                            icon = Icons.Rounded.NetworkCheck,
                            title = "Remove repeatedly unavailable servers",
                            subtitle = "Only remove after two failed proxy-test rounds at least 30 minutes apart; the active server is protected",
                            checked = settings.postUpdateRemoveDead,
                            onCheckedChange = { onUpdate(settings.copy(postUpdateRemoveDead = it)) }
                        )
                        SettingDivider()
                        SettingSwitch(
                            icon = Icons.Rounded.Speed,
                            title = "Sort by speed",
                            subtitle = "Put the fastest servers first in the subscription",
                            checked = settings.postUpdateSort,
                            onCheckedChange = { onUpdate(settings.copy(postUpdateSort = it)) }
                        )
                    }
                    SettingDivider()
                    SettingSwitch(
                        icon = Icons.Rounded.Language,
                        title = "Detect links in the clipboard",
                        subtitle = "Offer to import a copied server link when you open the app",
                        checked = settings.clipboardDetection,
                        onCheckedChange = { onUpdate(settings.copy(clipboardDetection = it)) }
                    )
                }
            }

            item {
                val sysCtx = androidx.compose.ui.platform.LocalContext.current
                SectionLabel("BACKUP & DIAGNOSTICS")
                SectionCard {
                    SettingRow(
                        icon = Icons.Rounded.Language,
                        title = "Export backup",
                        subtitle = "Profiles, subscriptions and settings. Contains your server keys, so keep the file private.",
                        onClick = { exportLauncher.launch("aether-backup.json") }
                    )
                    SettingDivider()
                    SettingRow(
                        icon = Icons.Rounded.CloudDownload,
                        title = "Restore backup",
                        subtitle = "Replaces everything with the contents of a backup file",
                        onClick = { importLauncher.launch(arrayOf("*/*")) }
                    )
                    SettingDivider()
                    SettingRow(
                        icon = Icons.Rounded.NetworkCheck,
                        title = "Diagnose",
                        subtitle = "One-tap network, DNS, TLS, proxy and exit-IP report",
                        onClick = onOpenDiagnose
                    )
                    SettingDivider()
                    SettingRow(
                        icon = Icons.Rounded.Info,
                        title = "Logs",
                        subtitle = "Live app and core logs with a level filter",
                        onClick = onOpenLogs
                    )
                    SettingDivider()
                    SettingRow(
                        icon = Icons.Rounded.Lock,
                        title = "Always-on VPN and kill switch",
                        subtitle = "Open Android's VPN settings, choose Aether, then turn on Always-on and Block connections without VPN",
                        onClick = {
                            runCatching {
                                sysCtx.startActivity(
                                    android.content.Intent(android.provider.Settings.ACTION_VPN_SETTINGS)
                                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    )
                }
            }

            item {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                Surface(
                    onClick = {
                        val text = com.aetherproxy.app.util.DiagLog.read(ctx)
                            .takeLast(60_000).ifBlank { "(log is empty)" }
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, text)
                        }
                        ctx.startActivity(
                            android.content.Intent.createChooser(send, "Share diagnostic log")
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Share diagnostic log",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            item {
                Surface(
                    onClick = { showResetDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                    contentColor = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Reset tunnel settings",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }

    if (showDnsDialog) {
        val hint = when (settings.dnsMode) {
            DnsMode.PLAIN -> "IP address, e.g. 1.1.1.1 or 8.8.8.8"
            DnsMode.DOH -> "DoH URL, e.g. https://1.1.1.1/dns-query"
            DnsMode.DOT -> "DoT host, e.g. tls://1.1.1.1"
        }
        EditValueDialog(
            title = "DNS server",
            description = hint,
            initial = settings.dns,
            keyboardType = KeyboardType.Uri,
            onDismiss = { showDnsDialog = false },
            onConfirm = {
                onUpdate(settings.copy(dns = it.trim()))
                showDnsDialog = false
            }
        )
    }

    if (showDnsModeDialog) {
        AlertDialog(
            onDismissRequest = { showDnsModeDialog = false },
            title = { Text("DNS mode") },
            text = {
                Column {
                    listOf(
                        DnsMode.PLAIN to "Plain DNS (UDP/TCP to an IP)",
                        DnsMode.DOH to "DNS-over-HTTPS (DoH, resolved inside the tunnel)"
                    ).forEach { (mode, label) ->
                        TextButton(
                            onClick = {
                                val dns = when {
                                    mode == settings.dnsMode -> settings.dns
                                    else -> VpnSettings.defaultDnsFor(mode)
                                }
                                onUpdate(settings.copy(dnsMode = mode, dns = dns))
                                showDnsModeDialog = false
                            }
                        ) { Text(label) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showDnsModeDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showMtuDialog) {
        EditValueDialog(
            title = "MTU",
            description = "1280–9000 bytes. The default 1500 works on most networks.",
            initial = settings.mtu.toString(),
            keyboardType = KeyboardType.Number,
            onDismiss = { showMtuDialog = false },
            onConfirm = {
                val mtu = it.toIntOrNull()?.coerceIn(1280, 9000)
                if (mtu != null) onUpdate(settings.copy(mtu = mtu))
                showMtuDialog = false
            }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset tunnel settings?") },
            text = { Text("DNS, MTU, IPv6, per-app routing and appearance return to defaults. Profiles are kept.") },
            confirmButton = {
                TextButton(onClick = {
                    onReset()
                    showResetDialog = false
                }) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.15.sp),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 7.dp)
    )
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingIcon(icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun SettingSwitch(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingIcon(icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingIcon(icon: ImageVector) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ElectricCyan.copy(alpha = 0.12f),
        contentColor = ElectricCyan
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(9.dp))
    }
}

@Composable
private fun InfoRow(icon: ImageVector, title: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingIcon(icon)
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingDivider() {
    androidx.compose.material3.HorizontalDivider(
        modifier = Modifier.padding(start = 48.dp, top = 2.dp, bottom = 2.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )
}

@Composable
private fun EditValueDialog(
    title: String,
    description: String,
    initial: String,
    keyboardType: KeyboardType,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value.trim()) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
