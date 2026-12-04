package com.aetherproxy.app.ui.components

import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.aetherproxy.app.data.model.ImportRequest

/** Anything opened from outside the app must be confirmed before it is imported. */
@Composable
fun ImportConfirmDialog(
    request: ImportRequest,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val (title, body) = when (request) {
        is ImportRequest.ShareLink -> {
            val uri = Uri.parse(request.link)
            "Import this server?" to
                "Type: ${uri.scheme}\nServer: ${uri.host ?: "unknown"}${if (uri.port > 0) ":${uri.port}" else ""}\n\n" +
                "This came from outside the app. Only import links you trust."
        }
        is ImportRequest.SubscriptionUrl ->
            "Add this subscription?" to
                "${if (request.name.isNotBlank()) request.name + "\n" else ""}${request.url}\n\n" +
                "This came from outside the app. Only add subscriptions from providers you trust."
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Import") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
