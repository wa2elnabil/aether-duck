package com.aetherproxy.app.ui.subscriptions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.data.model.Subscription
import com.aetherproxy.app.ui.components.SectionHeading
import com.aetherproxy.app.ui.theme.ConnectedGreen
import com.aetherproxy.app.ui.theme.DangerRed
import com.aetherproxy.app.ui.theme.ElectricCyan
import com.aetherproxy.app.util.Format

/** Subscription management embedded in the Home tab. */
@Composable
fun SubscriptionsSection(
    subscriptions: List<Subscription>,
    profiles: List<ProxyProfile>,
    refreshingIds: Set<String>,
    isBusy: Boolean,
    onAdd: (String, String, String) -> Unit,
    onEdit: (String, String, String, String) -> Unit,
    onRefresh: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onDelete: (String) -> Unit,
    preview: com.aetherproxy.app.data.repo.SubscriptionRepository.RefreshPreview?,
    onApplyPreview: () -> Unit,
    onDismissPreview: () -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Subscription?>(null) }
    var pendingDelete by remember { mutableStateOf<Subscription?>(null) }
    val clipboard = LocalClipboardManager.current
    val counts = remember(profiles) { profiles.groupingBy { it.subscriptionId }.eachCount() }
    val workingCounts = remember(profiles) {
        profiles.filter { it.lastProxyTestedAt != null && it.lastHttpLatencyMs != null }
            .groupingBy { it.subscriptionId }.eachCount()
    }
    val testedCounts = remember(profiles) {
        profiles.filter { it.lastProxyTestedAt != null }
            .groupingBy { it.subscriptionId }.eachCount()
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeading(
            title = "Subscriptions",
            subtitle = "${subscriptions.size} source${if (subscriptions.size == 1) "" else "s"} • ${profiles.size} nodes",
            trailing = {
                IconButton(
                    onClick = onRefreshAll,
                    enabled = subscriptions.any { !it.isManual } && refreshingIds.isEmpty()
                ) {
                    Icon(Icons.Rounded.Sync, contentDescription = "Update all subscriptions")
                }
                if (isBusy) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    TextButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add")
                    }
                }
            }
        )

        if (subscriptions.isEmpty()) {
            Text(
                "No subscriptions yet. Add a subscription URL from your provider.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        subscriptions.forEach { subscription ->
            SubscriptionCard(
                subscription = subscription,
                nodeCount = counts[subscription.id] ?: 0,
                workingCount = workingCounts[subscription.id] ?: 0,
                testedCount = testedCounts[subscription.id] ?: 0,
                refreshing = subscription.id in refreshingIds,
                onRefresh = { onRefresh(subscription.id) },
                onEdit = { editing = subscription },
                onDelete = { pendingDelete = subscription },
                onCopy = {
                    if (subscription.url.isNotBlank()) {
                        clipboard.setText(AnnotatedString(subscription.url))
                    }
                }
            )
        }
    }

    if (showAddDialog) {
        SubscriptionDialog(
            title = "Add subscription",
            confirmLabel = "Add",
            initialRemark = "",
            initialUrl = "",
            initialHeaders = "",
            busy = isBusy,
            onDismiss = { showAddDialog = false },
            onConfirm = { remark, url, headers ->
                onAdd(remark, url, headers)
                showAddDialog = false
            }
        )
    }

    editing?.let { subscription ->
        SubscriptionDialog(
            title = "Edit subscription",
            confirmLabel = "Save",
            initialRemark = subscription.remark,
            initialUrl = subscription.url,
            initialHeaders = subscription.customHeaders,
            busy = isBusy,
            onDismiss = { editing = null },
            onConfirm = { remark, url, headers ->
                onEdit(subscription.id, remark, url, headers)
                editing = null
            }
        )
    }

    preview?.let { update ->
        val subscription = subscriptions.firstOrNull { it.id == update.subscriptionId }
        AlertDialog(
            onDismissRequest = onDismissPreview,
            title = { Text("Review subscription update") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(subscription?.remark ?: "Subscription", style = MaterialTheme.typography.titleSmall)
                    Text("The current profile list has not been changed yet.", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PreviewCount("Added", update.addedCount, ConnectedGreen)
                        PreviewCount("Removed", update.removedCount, DangerRed)
                        PreviewCount("Kept", update.retainedCount, MaterialTheme.colorScheme.primary)
                    }
                    Text("New total: ${update.profiles.size} profiles", style = MaterialTheme.typography.bodyMedium)
                    if (update.skippedLines > 0) {
                        Text("${update.skippedLines} unsupported or invalid lines were skipped.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    if (update.removedCount > 0) {
                        Text("${update.removedCount} existing profiles will be removed when you apply this update.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onApplyPreview) { Text("Apply update") }
            },
            dismissButton = {
                TextButton(onClick = onDismissPreview) { Text("Keep current list") }
            }
        )
    }

    pendingDelete?.let { subscription ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete subscription?") },
            text = {
                Text("${subscription.remark} and its ${counts[subscription.id] ?: 0} profiles will be removed.")
            },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(subscription.id)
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
private fun PreviewCount(label: String, count: Int, tint: androidx.compose.ui.graphics.Color) {
    Surface(color = tint.copy(alpha = 0.10f), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(count.toString(), color = tint, style = MaterialTheme.typography.titleMedium)
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun SubscriptionCard(
    subscription: Subscription,
    nodeCount: Int,
    workingCount: Int,
    testedCount: Int,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        tonalElevation = 2.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(18.dp)) {
            if (!subscription.lastError.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.42f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(subscription.lastError.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (subscription.isManual) ElectricCyan.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.primaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (subscription.isManual) Icons.Rounded.Add else Icons.Rounded.CloudDownload,
                        contentDescription = null,
                        tint = if (subscription.isManual) ElectricCyan else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        subscription.remark,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        buildString {
                            if (subscription.isManual) append("Imported directly • ")
                            append("$nodeCount nodes")
                            if (testedCount > 0) append(" • $workingCount/$nodeCount working ($testedCount tested)")
                            else append(" • not tested")
                            if (!subscription.isManual) append(" • updated ${Format.relativeTime(subscription.updatedAt)}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!subscription.isManual) {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit subscription")
                    }
                    IconButton(onClick = onRefresh, enabled = !refreshing) {
                        if (refreshing) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Update subscription")
                        }
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete subscription",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (subscription.url.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            safeSubscriptionUrl(subscription.url),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = "Copy URL",
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            if (subscription.hasQuota || subscription.hasUserInfo) {
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "${Format.bytes(subscription.usedBytes)} used",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        if (subscription.hasQuota) {
                            "${Format.bytes((subscription.totalBytes - subscription.usedBytes).coerceAtLeast(0L))} left of ${Format.bytes(subscription.totalBytes)}"
                        } else "Unlimited",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (subscription.hasQuota) {
                    val fraction = (subscription.usedBytes.toFloat() / subscription.totalBytes.toFloat()).coerceIn(0f, 1f)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = when {
                            fraction > 0.9f -> DangerRed
                            fraction > 0.7f -> MaterialTheme.colorScheme.tertiary
                            else -> ConnectedGreen
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val nowSeconds = System.currentTimeMillis() / 1000L
                val secondsLeft = subscription.expireAtEpochSeconds - nowSeconds
                val daysLeft = secondsLeft / 86_400L
                val expiry = when {
                    subscription.expireAtEpochSeconds <= 0L -> "No expiry"
                    secondsLeft <= 0L -> "Expired ${Format.dateFromSeconds(subscription.expireAtEpochSeconds)}"
                    daysLeft == 0L -> "Expires today"
                    daysLeft < 60L -> "Expires in $daysLeft day${if (daysLeft == 1L) "" else "s"} • ${Format.dateFromSeconds(subscription.expireAtEpochSeconds)}"
                    else -> "Expires ${Format.dateFromSeconds(subscription.expireAtEpochSeconds)}"
                }
                Text(
                    expiry,
                    style = MaterialTheme.typography.labelMedium,
                    color = when {
                        subscription.expireAtEpochSeconds > 0L && secondsLeft <= 0L -> DangerRed
                        subscription.expireAtEpochSeconds > 0L && daysLeft <= 3L -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                if (subscription.updateIntervalHours > 0) {
                    Text(
                        "Provider interval ${subscription.updateIntervalHours}h",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!subscription.lastError.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = DangerRed,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        subscription.lastError,
                        style = MaterialTheme.typography.bodySmall,
                        color = DangerRed
                    )
                }
            }
        }
    }
}

/** Never render subscription credentials/tokens in the card; Copy still copies the exact URL. */
private fun safeSubscriptionUrl(raw: String): String = runCatching {
    val uri = android.net.Uri.parse(raw)
    val scheme = uri.scheme ?: "https"
    val host = uri.host ?: return@runCatching "Subscription URL hidden"
    "$scheme://$host/••••"
}.getOrDefault("Subscription URL hidden")

@Composable
private fun SubscriptionDialog(
    title: String,
    confirmLabel: String,
    initialRemark: String,
    initialUrl: String,
    initialHeaders: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String) -> Unit
) {
    var remark by remember(initialUrl) { mutableStateOf(initialRemark) }
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }
    var headers by remember(initialUrl) { mutableStateOf(initialHeaders) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "The URL should return a list of share links. HTTP and HTTPS are supported.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = remark,
                    onValueChange = { remark = it },
                    label = { Text("Name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Subscription URL") },
                    placeholder = { Text("https://example.com/sub") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = headers,
                    onValueChange = { headers = it },
                    label = { Text("Custom headers (optional)") },
                    placeholder = { Text("X-Device-Id: my-phone") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "One Name: Value per line, or a JSON object. Some providers need a device ID or token.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(remark, url, headers) },
                enabled = url.isNotBlank() && !busy
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(confirmLabel)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
