package com.aetherproxy.app.ui.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import kotlinx.coroutines.launch
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.rotate
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Share
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aetherproxy.app.data.model.ProfileCleanup
import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.util.Countries
import com.aetherproxy.app.data.model.Subscription
import com.aetherproxy.app.ui.components.EmptyState
import com.aetherproxy.app.ui.components.LatencyChip
import com.aetherproxy.app.ui.components.ProtocolBadge
import com.aetherproxy.app.ui.components.ScreenHeader
import com.aetherproxy.app.ui.components.protocolColor
import com.aetherproxy.app.util.Format

@Composable
fun ProfilesScreen(
    profiles: List<ProxyProfile>,
    subscriptions: List<Subscription>,
    selectedProfileId: String?,
    testingIds: Set<String>,
    onSelect: (String) -> Unit,
    onTestTcp: (ProxyProfile) -> Unit,
    onTestHttp: (ProxyProfile) -> Unit,
    onTestAll: () -> Unit,
    onTestSubscription: (String) -> Unit,
    onCancelTests: () -> Unit,
    onDelete: (String) -> Unit,
    onMove: (String, Boolean) -> Unit,
    onImportLink: (String) -> Unit,
    onRemoveProfiles: (Set<String>) -> Unit,
    onRetestTcp: (List<ProxyProfile>) -> Unit,
    onRetestLatency: (List<ProxyProfile>) -> Unit,
    filterCountry: String,
    filterProtocol: String,
    onFilterChange: (String, String) -> Unit,
    sortModeName: String,
    onSortModeChange: (String) -> Unit,
    onSaveTweaks: (ProxyProfile, String, String, String, String, String) -> Unit,
    onRedetectCountries: () -> Unit
) {
    val sortMode = remember(sortModeName) {
        runCatching { SortMode.valueOf(sortModeName) }.getOrDefault(SortMode.MANUAL)
    }
    var editing by remember { mutableStateOf<ProxyProfile?>(null) }
    var collapsedCsv by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val collapsedIds = remember(collapsedCsv) { collapsedCsv.split(',').filter { it.isNotEmpty() }.toSet() }
    var showMenu by remember { mutableStateOf(false) }
    var pendingRemoval by remember { mutableStateOf<Pair<String, Set<String>>?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var searchQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val visible = remember(profiles, filterCountry, filterProtocol, searchQuery) {
        val query = searchQuery.trim().lowercase()
        profiles.filter { profile ->
            com.aetherproxy.app.data.model.ProfileFilter.matches(profile, filterCountry, filterProtocol) &&
                (query.isEmpty() || profile.name.lowercase().contains(query) ||
                    profile.server.lowercase().contains(query) || profile.endpoint.lowercase().contains(query) ||
                    profile.protocol.name.lowercase().contains(query))
        }
    }
    val canReorder = sortMode == SortMode.MANUAL && filterCountry.isEmpty() && filterProtocol.isEmpty()

    // Leaving Profiles (or switching subscription) cancels in-flight tests.
    DisposableEffect(Unit) {
        onDispose { onCancelTests() }
    }
    var pendingDelete by remember { mutableStateOf<ProxyProfile?>(null) }

    val groups = remember(visible, subscriptions, sortMode) {
        val subscriptionById = subscriptions.associateBy { it.id }
        visible.groupBy { it.subscriptionId }
            .map { (subscriptionId, group) ->
                Group(
                    subscription = subscriptionById[subscriptionId]
                        ?: Subscription(
                            id = subscriptionId,
                            remark = if (subscriptionId == "manual") "Manual imports" else "Profiles",
                            url = ""
                        ),
                    profiles = sortProfiles(group, sortMode)
                )
            }
            .sortedBy { it.subscription.createdAt }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(
                title = "Profiles",
                subtitle = if (visible.size == profiles.size) "${profiles.size} node${if (profiles.size == 1) "" else "s"} across ${groups.size} source${if (groups.size == 1) "" else "s"}" else "${visible.size} of ${profiles.size} nodes match",
                actions = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = if (testingIds.isNotEmpty()) onCancelTests else onTestAll,
                            enabled = testingIds.isNotEmpty() || profiles.isNotEmpty()
                        ) {
                            Icon(
                                if (testingIds.isNotEmpty()) Icons.Rounded.Close else Icons.Rounded.Speed,
                                contentDescription = if (testingIds.isNotEmpty()) "Cancel tests" else "Test all proxies"
                            )
                        }
                        Box {
                            IconButton(onClick = { showMenu = true }, enabled = profiles.isNotEmpty()) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "Clean up and retest")
                            }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Re-detect countries") },
                                    onClick = { showMenu = false; onRedetectCountries() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Retest TCP") },
                                    onClick = { showMenu = false; onRetestTcp(visible) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Retest proxy latency") },
                                    onClick = { showMenu = false; onRetestLatency(visible) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Remove invalid") },
                                    onClick = {
                                        showMenu = false
                                        pendingRemoval = "invalid" to ProfileCleanup.invalidIds(visible)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Remove duplicates") },
                                    onClick = {
                                        showMenu = false
                                        pendingRemoval = "duplicate" to ProfileCleanup.duplicateIds(visible)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Remove unavailable") },
                                    onClick = {
                                        showMenu = false
                                        pendingRemoval = "unavailable" to ProfileCleanup.unavailableIds(visible)
                                    }
                                )
                            }
                        }
                    }
                }
            )

            if (testingIds.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "Testing ${testingIds.size} server${if (testingIds.size == 1) "" else "s"}…",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onCancelTests) {
                            Text("Cancel")
                        }
                    }
                }
            }

            if (profiles.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("Search name, server, or protocol") },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    }
                )
                com.aetherproxy.app.ui.components.FilterBar(
                    profiles = profiles,
                    country = filterCountry,
                    protocol = filterProtocol,
                    onCountry = { onFilterChange(it, filterProtocol) },
                    onProtocol = { onFilterChange(filterCountry, it) },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SortMode.values().forEach { mode ->
                        FilterChip(
                            selected = sortMode == mode,
                            onClick = { onSortModeChange(mode.name) },
                            label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }

            if (profiles.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.AddLink,
                    title = "No profiles",
                    description = "Import a subscription URL first, or paste a single ss://, trojan://, vless:// or hysteria2:// link.",
                    actionLabel = "Import share link",
                    onAction = { showImportDialog = true }
                )
            } else if (visible.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.AddLink,
                    title = "No matches",
                    description = "Try another search term, country, or protocol filter.",
                    actionLabel = "Clear search and filters",
                    onAction = { searchQuery = ""; onFilterChange("", "") }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    groups.forEach { group ->
                        item(key = "header-${group.subscription.id}") {
                            GroupHeader(
                                subscription = group.subscription,
                                count = group.profiles.size,
                                testing = group.profiles.any { it.id in testingIds },
                                collapsed = group.subscription.id in collapsedIds,
                                onToggle = {
                                    val id = group.subscription.id
                                    collapsedCsv = (if (id in collapsedIds) collapsedIds - id else collapsedIds + id)
                                        .joinToString(",")
                                },
                                onTest = { onTestSubscription(group.subscription.id) }
                            )
                        }
                        items(
                            if (group.subscription.id in collapsedIds) emptyList<ProxyProfile>() else group.profiles,
                            key = { it.id }
                        ) { profile ->
                            ProfileRow(
                                profile = profile,
                                selected = profile.id == selectedProfileId,
                                testing = profile.id in testingIds,
                                canReorder = canReorder,
                                onSelect = { onSelect(profile.id) },
                                onTestTcp = { onTestTcp(profile) },
                                onTestHttp = { onTestHttp(profile) },
                                onEdit = { editing = profile },
                                onDelete = { pendingDelete = profile },
                                onMove = { up -> onMove(profile.id, up) }
                            )
                        }
                        item(key = "spacer-${group.subscription.id}") {
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showImportDialog = true },
            icon = { Icon(Icons.Rounded.AddLink, contentDescription = null) },
            text = { Text("Import link") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
        )
    }

    if (showImportDialog) {
        ImportLinkDialog(
            onDismiss = { showImportDialog = false },
            onImport = {
                onImportLink(it)
                showImportDialog = false
            }
        )
    }

    editing?.let { profile ->
        EditTweaksDialog(
            profile = profile,
            onDismiss = { editing = null },
            onSave = { name, sni, host, path, pin ->
                onSaveTweaks(profile, name, sni, host, path, pin)
                editing = null
            }
        )
    }

    pendingRemoval?.let { (kind, ids) ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text(if (ids.isEmpty()) "Nothing to remove" else "Remove $kind profiles?") },
            text = {
                Text(
                    if (ids.isEmpty()) "No $kind profiles were found." +
                        if (kind == "unavailable") " Run a TCP or latency test first." else ""
                    else "${ids.size} profile(s) will be removed. This cannot be undone."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (ids.isNotEmpty()) onRemoveProfiles(ids)
                    pendingRemoval = null
                }) { Text(if (ids.isEmpty()) "OK" else "Remove") }
            },
            dismissButton = {
                if (ids.isNotEmpty()) {
                    TextButton(onClick = { pendingRemoval = null }) { Text("Cancel") }
                }
            }
        )
    }

    pendingDelete?.let { profile ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete profile?") },
            text = { Text("${profile.name} will be removed. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(profile.id)
                    pendingDelete = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun GroupHeader(
    subscription: Subscription,
    count: Int,
    testing: Boolean,
    collapsed: Boolean,
    onToggle: () -> Unit,
    onTest: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(top = 14.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Rounded.ArrowDropDown,
            contentDescription = if (collapsed) "Expand" else "Collapse",
            modifier = Modifier
                .size(24.dp)
                .rotate(if (collapsed) -90f else 0f)
        )
        Column(Modifier.weight(1f)) {
            Text(
                subscription.remark,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                if (subscription.isManual) "Imported directly" else "Updated ${Format.relativeTime(subscription.updatedAt)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (testing) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp
            )
            Spacer(Modifier.width(8.dp))
        } else {
            IconButton(onClick = onTest, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Rounded.Speed,
                    contentDescription = "Test this subscription",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = CircleShape
        ) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun ProfileRow(
    profile: ProxyProfile,
    selected: Boolean,
    testing: Boolean,
    canReorder: Boolean,
    onSelect: () -> Unit,
    onTestTcp: () -> Unit,
    onTestHttp: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMove: (Boolean) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val accent = protocolColor(profile.protocol)
    var dragOffset by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var rowHeight by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(1) }
    val spacingPx = with(density) { 8.dp.toPx() }

    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
        else MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        tonalElevation = if (selected) 3.dp else 1.dp,
        border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, accent)
        else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.58f)),
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { rowHeight = it.height.coerceAtLeast(1) }
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer {
                translationY = dragOffset
                val scale = if (dragging) 1.02f else 1f
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(canReorder) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        if (canReorder) {
                            dragging = true
                            dragOffset = 0f
                            haptic.performHapticFeedback(
                                androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress
                            )
                        } else {
                            android.widget.Toast.makeText(
                                context,
                                "Clear the filters and use Manual sorting to reorder",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onDrag = { change, amount ->
                        if (dragging) {
                            change.consume()
                            dragOffset += amount.y
                            val step = rowHeight + spacingPx
                            while (dragOffset > step) {
                                onMove(false)
                                dragOffset -= step
                            }
                            while (dragOffset < -step) {
                                onMove(true)
                                dragOffset += step
                            }
                        }
                    },
                    onDragEnd = {
                        dragging = false
                        dragOffset = 0f
                    },
                    onDragCancel = {
                        dragging = false
                        dragOffset = 0f
                    }
                )
            }
    ) {
        Column(Modifier.padding(start = 14.dp, end = 10.dp, top = 14.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SelectionDot(selected, accent)
                Spacer(Modifier.width(10.dp))
                ProtocolBadge(profile.protocol, small = true)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        profile.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    val countryText = remember(profile.countryCode, profile.name) {
                        Countries.codeFor(profile)
                            ?.let { "${Countries.flag(it)} ${Countries.displayName(it)}  •  " }
                            .orEmpty()
                    }
                    Text(
                        countryText + profile.endpoint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val tcpTested = profile.lastTcpTestedAt != null
                    val proxyTested = profile.lastProxyTestedAt != null
                    LatencyChip(
                        label = "DNS",
                        latencyMs = profile.lastDnsLatencyMs,
                        testing = testing,
                        timedOut = tcpTested && profile.lastDnsLatencyMs == null &&
                            profile.protocol != com.aetherproxy.app.data.model.ProxyProtocol.HYSTERIA2
                    )
                    LatencyChip(
                        label = "TCP",
                        latencyMs = profile.lastTcpLatencyMs,
                        testing = testing,
                        timedOut = tcpTested &&
                            profile.protocol != com.aetherproxy.app.data.model.ProxyProtocol.HYSTERIA2 &&
                            profile.lastTcpLatencyMs == null
                    )
                    LatencyChip(
                        label = "Proxy",
                        latencyMs = profile.lastHttpLatencyMs,
                        testing = testing,
                        timedOut = proxyTested && profile.lastHttpLatencyMs == null
                    )
                }
                RowAction(Icons.Rounded.NetworkCheck, "Test TCP", onTestTcp)
                RowAction(Icons.Rounded.Speed, "Proxy latency", onTestHttp)
                RowAction(Icons.Rounded.Share, "Share", onClick = {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, profile.rawLink)
                    }
                    context.startActivity(
                        android.content.Intent.createChooser(send, "Share ${profile.name}")
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                })
                RowAction(Icons.Rounded.Edit, "Edit", onEdit)
                RowAction(
                    Icons.Rounded.DeleteOutline,
                    "Delete",
                    onDelete,
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun RowAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    tint: androidx.compose.ui.graphics.Color = androidx.compose.material3.LocalContentColor.current
) {
    IconButton(onClick = onClick, modifier = Modifier.size(30.dp)) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SelectionDot(selected: Boolean, accent: Color) {
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(CircleShape)
            .border(
                width = if (selected) 5.dp else 1.5.dp,
                color = if (selected) accent else MaterialTheme.colorScheme.outline,
                shape = CircleShape
            )
            .background(if (selected) Color.Transparent else Color.Transparent)
    )
}

@Composable
private fun ImportLinkDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var link by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import share link") },
        text = {
            Column {
                Text(
                    "Paste one link. Supported schemes: ss://, trojan://, vless://, hysteria2:// or hy2://.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it },
                    label = { Text("Share link") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onImport(link) },
                enabled = link.isNotBlank()
            ) { Text("Import") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private data class Group(
    val subscription: Subscription,
    val profiles: List<ProxyProfile>
)

private enum class SortMode(val label: String) {
    MANUAL("Manual"),
    COUNTRY("Country"),
    PROTOCOL("Protocol"),
    TCP("TCP"),
    LATENCY("Latency")
}

private fun sortProfiles(list: List<ProxyProfile>, mode: SortMode): List<ProxyProfile> = when (mode) {
    SortMode.MANUAL -> list.sortedBy { it.sortOrder }
    SortMode.COUNTRY -> list.sortedWith(
        compareBy<ProxyProfile>(
            { Countries.countryOf(it) == Countries.UNKNOWN },
            { Countries.countryOf(it) },
            { it.name.lowercase() }
        )
    )
    SortMode.PROTOCOL -> list.sortedWith(
        compareBy<ProxyProfile>(
            { it.protocol.displayName },
            { it.lastHttpLatencyMs ?: Long.MAX_VALUE }
        )
    )
    SortMode.TCP -> list.sortedWith(
        compareBy<ProxyProfile> { it.lastTcpLatencyMs ?: Long.MAX_VALUE }.thenBy { it.sortOrder }
    )
    SortMode.LATENCY -> list.sortedWith(
        compareBy<ProxyProfile>(
            { it.lastHttpLatencyMs ?: Long.MAX_VALUE },
            { it.lastTcpLatencyMs ?: Long.MAX_VALUE }
        )
    )
}

@Composable
private fun EditTweaksDialog(
    profile: ProxyProfile,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(profile.name) }
    var sni by remember { mutableStateOf(profile.customSni.orEmpty()) }
    var host by remember { mutableStateOf(profile.customHost.orEmpty()) }
    var path by remember { mutableStateOf(profile.customPath.orEmpty()) }
    var pin by remember { mutableStateOf(profile.customPinnedCert.orEmpty()) }
    var fetching by remember { mutableStateOf(false) }
    var fetchError by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit profile") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())
            ) {
                Text(
                    "Override how this node presents itself. Leave blank to use the link's values. " +
                        "Changes apply on the next connection.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text("Name") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = sni, onValueChange = { sni = it }, singleLine = true,
                    label = { Text("SNI (TLS server name)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = host, onValueChange = { host = it }, singleLine = true,
                    label = { Text("Host header / HTTP injection host") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = path, onValueChange = { path = it }, singleLine = true,
                    label = { Text("Path") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pin, onValueChange = { pin = it },
                    label = { Text("Pinned certificate (SHA-256)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        enabled = !fetching,
                        onClick = {
                            fetching = true
                            fetchError = null
                            scope.launch {
                                val result = runCatching {
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        com.aetherproxy.app.core.CertFingerprint.fetch(
                                            profile.server,
                                            profile.port,
                                            sni.ifBlank { profile.sni.orEmpty() }
                                        )
                                    }
                                }
                                result.onSuccess { pin = it }
                                result.onFailure { fetchError = it.message ?: "Could not read the certificate" }
                                fetching = false
                            }
                        }
                    ) { Text(if (fetching) "Fetching…" else "Fetch from server") }
                }
                Text(
                    fetchError ?: "Trusts only this certificate instead of the normal check. " +
                        "Use it when the SNI doesn't match the server's certificate; it replaces the old " +
                        "'allow insecure' option, which Xray no longer supports. Fetch it over a network you trust.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (fetchError != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, sni, host, path, pin) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
