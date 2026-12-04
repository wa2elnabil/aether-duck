package com.aetherproxy.app.ui.logs

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aetherproxy.app.ui.components.ScreenHeader
import com.aetherproxy.app.util.DiagLog
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private enum class Source(val label: String) { APP("App"), CORE("Core") }
private enum class Level(val label: String) { ALL("All"), DEBUG("Debug"), INFO("Info"), WARNING("Warning"), ERROR("Error") }

private fun levelOf(line: String, source: Source): Level {
    if (source == Source.CORE) {
        val lower = line.lowercase()
        return when {
            "[error]" in lower -> Level.ERROR
            "[warning]" in lower -> Level.WARNING
            "[info]" in lower -> Level.INFO
            "[debug]" in lower -> Level.DEBUG
            else -> Level.INFO
        }
    }
    val lower = line.lowercase()
    return when {
        listOf("failed", "failure", "crash", "exception", "fatal", "error").any { it in lower } -> Level.ERROR
        listOf("warning", "retry", "timeout", "fallback", "degraded").any { it in lower } -> Level.WARNING
        listOf("debug", "trace").any { it in lower } -> Level.DEBUG
        else -> Level.INFO
    }
}

/** Live view of the app log and the Xray core log, with a level filter. */
@Composable
fun LogScreen(
    coreLogLevel: String,
    onCoreLogLevelChange: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var source by remember { mutableStateOf(Source.APP) }
    var level by remember { mutableStateOf(Level.ALL) }
    var lines by remember { mutableStateOf(emptyList<String>()) }
    var query by remember { mutableStateOf("") }
    var followLatest by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()

    LaunchedEffect(source) {
        while (true) {
            val text = withContext(Dispatchers.IO) {
                when (source) {
                    Source.APP -> DiagLog.read(context)
                    Source.CORE -> runCatching {
                        File(context.filesDir, "xray.log").takeIf { it.exists() }?.readText().orEmpty()
                    }.getOrDefault("")
                }
            }
            val layout = listState.layoutInfo
            followLatest = layout.totalItemsCount == 0 ||
                (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) >= layout.totalItemsCount - 2
            lines = text.takeLast(120_000).lines().filter { it.isNotBlank() }
            delay(1_000L)
        }
    }

    val shown = remember(lines, level, source, query) {
        val byLevel = if (level == Level.ALL) lines else lines.filter { levelOf(it, source) == level }
        val needle = query.trim()
        if (needle.isEmpty()) byLevel else byLevel.filter { it.contains(needle, ignoreCase = true) }
    }
    val errorCount = remember(shown, source) { shown.count { levelOf(it, source) == Level.ERROR } }
    val warningCount = remember(shown, source) { shown.count { levelOf(it, source) == Level.WARNING } }
    LaunchedEffect(shown.size) {
        if (followLatest && shown.isNotEmpty()) listState.scrollToItem(shown.lastIndex)
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = "Logs", subtitle = "${shown.size} line${if (shown.size == 1) "" else "s"}") {
            Row {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                IconButton(onClick = {
                    val redacted = shown.joinToString("\n") { redactSecrets(it) }
                        .takeLast(60_000)
                        .ifBlank { "(empty)" }
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, redacted)
                    }
                    context.startActivity(
                        Intent.createChooser(send, "Share log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }) { Icon(Icons.Rounded.Share, contentDescription = "Share log") }
                IconButton(onClick = {
                    if (source == Source.APP) {
                        DiagLog.clear(context)
                    } else {
                        runCatching { File(context.filesDir, "xray.log").writeText("") }
                    }
                    lines = emptyList()
                }) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear log") }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Source.values().forEach {
                FilterChip(selected = source == it, onClick = { source = it }, label = { Text(it.label) })
            }
            Level.values().forEach {
                FilterChip(selected = level == it, onClick = { level = it }, label = { Text(it.label) })
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            singleLine = true,
            placeholder = { Text("Search log messages") },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear search")
                    }
                }
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("${shown.size} shown", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("$errorCount errors", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            Text("$warningCount warnings", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
        }
        if (source == Source.CORE) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Core detail:", style = MaterialTheme.typography.labelMedium)
                listOf("error", "warning", "info", "debug").forEach {
                    FilterChip(
                        selected = coreLogLevel == it,
                        onClick = { onCoreLogLevelChange(it) },
                        label = { Text(it.replaceFirstChar { c -> c.uppercase() }) }
                    )
                }
            }
            Text(
                "Applies the next time you connect.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
        ) {
            if (shown.isEmpty()) {
                item {
                    Text(
                        if (lines.isEmpty()) "Nothing logged yet." else "No log lines match these filters.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
            items(shown) { line ->
                Text(
                    line,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = when (levelOf(line, source)) {
                        Level.ERROR -> MaterialTheme.colorScheme.error
                        Level.WARNING -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }
    }
}

/**
 * Best-effort redaction before sharing logs. Masks common credential and share-link
 * patterns so exported logs are safer to post in bug reports.
 */
private fun redactSecrets(line: String): String {
    var out = line
    // Full share links
    out = Regex(
        """(?i)\b(vless|trojan|ss|ssr|hysteria2?|hy2|vmess)://[^\s"']+"""
    ).replace(out) { m -> "${m.groupValues[1]}://***" }
    // UUID-looking tokens
    out = Regex(
        """\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b"""
    ).replace(out, "********-****-****-****-************")
    // password / auth / uuid / token / pbk style key=value
    out = Regex(
        """(?i)\b(password|passwd|pass|auth|uuid|token|secret|pbk|psk|private[_-]?key)\s*[:=]\s*([^\s,"'}]+)"""
    ).replace(out) { m -> "${m.groupValues[1]}=***" }
    // Basic auth user:pass@host
    out = Regex("""(?i)\b([a-z0-9._%+-]+):([^\s/@]{3,})@""").replace(out) { m ->
        "${m.groupValues[1]}:***@"
    }
    return out
}
