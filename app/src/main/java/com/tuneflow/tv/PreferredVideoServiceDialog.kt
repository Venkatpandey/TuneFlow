package com.tuneflow.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuneflow.core.design.TuneFlowShapes
import com.tuneflow.feature.video.PreferredVideoServiceHealth
import com.tuneflow.feature.video.checkPreferredVideoServiceHealth
import com.tuneflow.feature.video.normalizePreferredVideoServiceUrl
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun PreferredVideoServiceDialog(
    currentUrl: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draftUrl by remember(currentUrl) { mutableStateOf(currentUrl) }
    var error by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<PreferredVideoServiceHealth?>(null) }
    var testJob by remember { mutableStateOf<Job?>(null) }
    val urlFocusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier =
                    Modifier
                        .width(720.dp)
                        .clip(TuneFlowShapes.panel)
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "Preferred video service",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Enter the LAN address of the TuneFlow Docker service. Example: http://192.168.0.128:8090",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = draftUrl,
                    onValueChange = {
                        draftUrl = it
                        error = null
                        testJob?.cancel()
                        testJob = null
                        testing = false
                        testResult = null
                    },
                    label = { Text("Service URL") },
                    placeholder = { Text("http://192.168.0.128:8090") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    isError = error != null,
                    supportingText = error?.let { message -> ({ Text(message) }) },
                    shape = TuneFlowShapes.row,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(urlFocusRequester),
                )
                Text(
                    text = "No authentication. Use only on a trusted LAN. Leaving it disabled keeps normal video search available.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                testResult?.let { result ->
                    Text(
                        text = preferredVideoServiceHealthText(result),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = TuneFlowShapes.row,
                    ) {
                        Text("Cancel")
                    }
                    OutlinedButton(
                        onClick = {
                            onSave("")
                            onDismiss()
                        },
                        shape = TuneFlowShapes.row,
                    ) {
                        Text("Disable")
                    }
                    OutlinedButton(
                        onClick = {
                            val normalized = normalizePreferredVideoServiceUrl(draftUrl)
                            if (normalized.isNullOrEmpty()) {
                                error = "Enter a valid HTTP or HTTPS service URL."
                                testResult = null
                            } else {
                                testJob?.cancel()
                                lateinit var currentJob: Job
                                currentJob =
                                    scope.launch {
                                        testing = true
                                        testResult = null
                                        try {
                                            testResult = checkPreferredVideoServiceHealth(normalized)
                                        } finally {
                                            if (testJob === currentJob) {
                                                testing = false
                                                testJob = null
                                            }
                                        }
                                    }
                                testJob = currentJob
                            }
                        },
                        enabled = draftUrl.isNotBlank() && !testing,
                        shape = TuneFlowShapes.row,
                    ) {
                        Text(if (testing) "Testing…" else "Test connection")
                    }
                    Button(
                        onClick = {
                            val normalized = normalizePreferredVideoServiceUrl(draftUrl)
                            if (normalized.isNullOrEmpty()) {
                                error = "Enter a valid HTTP or HTTPS service URL."
                            } else {
                                onSave(normalized)
                                onDismiss()
                            }
                        },
                        shape = TuneFlowShapes.row,
                    ) {
                        Text("Save")
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        urlFocusRequester.requestFocus()
    }
}

private fun preferredVideoServiceHealthText(result: PreferredVideoServiceHealth): String =
    when (result) {
        PreferredVideoServiceHealth.Disabled -> "Enter a service URL to test."
        PreferredVideoServiceHealth.Reachable -> "Service reachable."
        PreferredVideoServiceHealth.Incompatible -> "Server responded, but it is not a TuneFlow video service."
        PreferredVideoServiceHealth.Unavailable -> "Service unreachable."
    }
