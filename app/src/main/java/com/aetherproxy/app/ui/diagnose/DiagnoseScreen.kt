package com.aetherproxy.app.ui.diagnose

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aetherproxy.app.ui.components.SectionCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnoseScreen(
    report: DiagnoseReport?,
    running: Boolean,
    onRun: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = { Text("Diagnose") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (report?.finishedAt != null) {
                        IconButton(
                            onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Aether Proxy diagnose report")
                                    putExtra(Intent.EXTRA_TEXT, report.asShareText())
                                }
                                context.startActivity(Intent.createChooser(send, "Share report"))
                            }
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share")
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionCard(contentPadding = PaddingValues(18.dp)) {
                    Text("Connection health", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Checks network, DNS, server reachability, TLS, the proxy path and your exit IP, then builds a shareable report.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item {
                Button(
                    onClick = onRun,
                    enabled = !running,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (running) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Running…")
                    } else {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (report == null) "Run diagnose" else "Run again")
                    }
                }
            }
            if (report != null) {
                item {
                    DiagnosisSummary(report = report)
                }
                items(report.checks, key = { it.id }) { check ->
                    CheckRow(check)
                }
                if (report.exitIp != null) {
                    item {
                        SectionCard(contentPadding = PaddingValues(18.dp)) {
                            Text("Exit IP", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                report.exitIp + (report.exitCountry?.let { " • $it" } ?: ""),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckRow(check: DiagnoseCheck) {
    val (icon, tint) = when (check.status) {
        CheckStatus.PASS -> Icons.Rounded.CheckCircle to MaterialTheme.colorScheme.primary
        CheckStatus.WARN -> Icons.Rounded.Warning to MaterialTheme.colorScheme.tertiary
        CheckStatus.FAIL -> Icons.Rounded.Error to MaterialTheme.colorScheme.error
        CheckStatus.RUNNING -> Icons.Rounded.Info to MaterialTheme.colorScheme.secondary
        CheckStatus.SKIPPED, CheckStatus.PENDING -> Icons.Rounded.Info to MaterialTheme.colorScheme.outline
    }
    SectionCard(contentPadding = PaddingValues(16.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            if (check.status == CheckStatus.RUNNING) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            } else {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(check.title, style = MaterialTheme.typography.titleSmall)
                if (check.detail.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        check.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}


@Composable
private fun DiagnosisSummary(report: DiagnoseReport) {
    val failed = report.checks.filter { it.status == CheckStatus.FAIL }
    val warnings = report.checks.filter { it.status == CheckStatus.WARN }
    val pending = report.checks.any { it.status == CheckStatus.PENDING || it.status == CheckStatus.RUNNING }
    val (headline, advice, tint) = when {
        pending -> Triple("Diagnosis in progress", "Wait for all checks to finish before drawing conclusions.", MaterialTheme.colorScheme.secondary)
        failed.isNotEmpty() -> {
            val ids = failed.map { it.id }.toSet()
            val message = when {
                "network" in ids -> "The phone has no validated network connection. Check Wi‑Fi/mobile data, captive portals, or airplane mode."
                "dns" in ids -> "The phone's system DNS lookup failed. Check the current network or its DNS configuration; this is separate from the VPN tunnel DNS setting."
                "server" in ids -> "The selected server did not accept a TCP connection. Verify the endpoint and port, then check whether the network blocks that transport."
                "tls" in ids -> "The TLS handshake failed. Verify the server's TLS/SNI configuration and certificate; REALITY and non-TLS profiles are intentionally skipped."
                "proxy" in ids -> "The proxy path failed. Check the profile credentials, protocol parameters, and server-side availability."
                "exit" in ids -> "The public exit address could not be determined. The tunnel may still be connecting, or the exit-IP probe may be blocked."
                else -> "Review the failed checks below. A DNS-path configuration note is not itself proof of a DNS leak."
            }
            Triple("${failed.size} check${if (failed.size == 1) "" else "s"} failed", message, MaterialTheme.colorScheme.error)
        }
        warnings.isNotEmpty() -> Triple("Connection has warnings", "Review the warnings below. A warning is not necessarily a connection failure.", MaterialTheme.colorScheme.tertiary)
        report.finishedAt != null -> Triple("All completed checks passed", "No failure was detected by this diagnostic run.", MaterialTheme.colorScheme.primary)
        else -> Triple("Diagnostic report", "Run the checks to inspect network and proxy health.", MaterialTheme.colorScheme.secondary)
    }
    SectionCard(contentPadding = PaddingValues(18.dp)) {
        Text(headline, style = MaterialTheme.typography.titleMedium, color = tint)
        Spacer(Modifier.height(6.dp))
        Text(advice, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (failed.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Failed: ${failed.joinToString { it.title }}", style = MaterialTheme.typography.labelMedium)
        }
    }
}
