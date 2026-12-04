package com.aetherproxy.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aetherproxy.app.data.model.ProfileFilter
import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.util.Countries
import java.util.Locale

private fun countryLabel(code: String): String =
    if (code == ProfileFilter.UNKNOWN_COUNTRY) "Unknown" else "${Countries.flag(code)} ${Countries.displayName(code)}"

private fun countrySortName(code: String): String =
    if (code == ProfileFilter.UNKNOWN_COUNTRY) "Unknown"
    else Countries.displayName(code)

/** Country + protocol pickers; the choice is a filter, not just an ordering. */
@Composable
fun FilterBar(
    profiles: List<ProxyProfile>,
    country: String,
    protocol: String,
    onCountry: (String) -> Unit,
    onProtocol: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // Alphabetical by country name only — never pin the selected or connected country.
    val countries = remember(profiles) {
        profiles.groupingBy { Countries.codeFor(it) ?: ProfileFilter.UNKNOWN_COUNTRY }
            .eachCount()
            .entries
            .sortedWith(
                compareBy(
                    { it.key == ProfileFilter.UNKNOWN_COUNTRY },
                    { countrySortName(it.key).lowercase(Locale.ROOT) }
                )
            )
    }
    val protocols = remember(profiles) {
        profiles.groupingBy { it.protocol }.eachCount().entries.sortedBy { it.key.displayName }
    }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterPill(
            label = if (country.isEmpty()) "All countries" else countryLabel(country),
            active = country.isNotEmpty(),
            modifier = Modifier.weight(1f)
        ) { close ->
            DropdownMenuItem(
                text = { Text("All countries (${profiles.size})") },
                onClick = { onCountry(""); close() }
            )
            countries.forEach { (code, count) ->
                DropdownMenuItem(
                    text = { Text("${countryLabel(code)} ($count)") },
                    onClick = { onCountry(code); close() }
                )
            }
        }
        FilterPill(
            label = if (protocol.isEmpty()) "All protocols" else protocolName(protocol),
            active = protocol.isNotEmpty(),
            modifier = Modifier.weight(1f)
        ) { close ->
            DropdownMenuItem(
                text = { Text("All protocols (${profiles.size})") },
                onClick = { onProtocol(""); close() }
            )
            protocols.forEach { (p, count) ->
                DropdownMenuItem(
                    text = { Text("${p.displayName} ($count)") },
                    onClick = { onProtocol(p.name); close() }
                )
            }
        }
    }
}

/** Single country picker for Home: the choice selects that country's fastest server. */
@Composable
fun CountryPicker(
    profiles: List<ProxyProfile>,
    country: String,
    onCountry: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // Alphabetical by country name only — never pin the selected or connected country.
    val countries = remember(profiles) {
        profiles.groupingBy { Countries.codeFor(it) ?: ProfileFilter.UNKNOWN_COUNTRY }
            .eachCount()
            .entries
            .sortedWith(
                compareBy(
                    { it.key == ProfileFilter.UNKNOWN_COUNTRY },
                    { countrySortName(it.key).lowercase(Locale.ROOT) }
                )
            )
    }
    FilterPill(
        label = if (country.isEmpty()) "Fastest overall" else countryLabel(country),
        active = country.isNotEmpty(),
        modifier = modifier.fillMaxWidth()
    ) { close ->
        DropdownMenuItem(
            text = { Text("Fastest overall (${profiles.size})") },
            onClick = { onCountry(""); close() }
        )
        countries.forEach { (code, count) ->
            DropdownMenuItem(
                text = { Text("${countryLabel(code)} ($count)") },
                onClick = { onCountry(code); close() }
            )
        }
    }
}

private fun protocolName(name: String): String =
    com.aetherproxy.app.data.model.ProxyProtocol.values().firstOrNull { it.name == name }?.displayName ?: name

@Composable
private fun FilterPill(
    label: String,
    active: Boolean,
    modifier: Modifier,
    items: @Composable ColumnScope.(close: () -> Unit) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface(
            onClick = { open = true },
            shape = RoundedCornerShape(50),
            color = if (active) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items(this, { open = false })
        }
    }
}
