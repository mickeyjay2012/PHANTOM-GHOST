package com.phantom.ghost.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.phantom.ghost.memory.ProfileManager
import com.phantom.ghost.model.ModelStatus

/** Named profile dashboard surface; all memory data remains on-device. */
@Composable
fun ProfileDashboardScreen(
    profileManager: ProfileManager,
    onOpenSettings: () -> Unit = {}
) {
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        PhantomBrandHeader(compact = true)
        GlassCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(com.phantom.ghost.R.drawable.phantom_emblem_official),
                    contentDescription = "PHANTOM GHOST avatar",
                    modifier = Modifier.size(76.dp),
                    contentScale = ContentScale.Fit
                )
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("GHOST IDENTITY", style = PhantomType.label, color = PhantomColors.GhostCyan)
                    Text(profileManager.ghostName, style = PhantomType.heading, color = PhantomColors.GhostWhite)
                    Text("LOCAL PROFILE · ${profileManager.localProfileId.take(8).uppercase()}",
                        style = PhantomType.data, color = PhantomColors.Muted)
                }
            }
        }
        Text("MEMORY GRAPH", style = PhantomType.label, color = PhantomColors.PhantomPurple)
        MemoryGraph(Modifier.fillMaxWidth().height(160.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Text("SETTINGS", style = PhantomType.label, color = PhantomColors.GhostCyan)
            Text("Identity, voice-input preferences, and local memory controls.", color = PhantomColors.GhostWhite)
            TextButton(onClick = onOpenSettings, modifier = Modifier.align(Alignment.End)) {
                Text("OPEN SETTINGS", style = PhantomType.label, color = PhantomColors.GhostCyan)
            }
        }
    }
}

/** Glass-finished proactive notice with the brand's cyan leading edge. */
@Composable
fun ProactiveBanner(text: String, onClick: () -> Unit) {
    SmartNotificationBanner(text, onClick)
}

/** Consistent entry point for the existing model and device-health screen. */
@Composable
fun SystemHealthScreen(
    status: ModelStatus,
    progress: Float,
    error: String?,
    whisperModelLabel: String = "Not loaded",
    voiceProvenance: String = "Voice output not loaded",
    onDownloadOrLoad: () -> Unit,
    onForceRedownload: () -> Unit,
    contextTokens: Int = 1024,
    onContextTokensChange: (Int) -> Unit = {}
) {
    ModelManagerScreen(
        status = status,
        progress = progress,
        whisperModelLabel = whisperModelLabel,
        voiceProvenance = voiceProvenance,
        error = error,
        onDownloadOrLoad = onDownloadOrLoad,
        onForceRedownload = onForceRedownload,
        contextTokens = contextTokens,
        onContextTokensChange = onContextTokensChange
    )
}

/** Voice setup is permission-based; this build does not record or enroll a voiceprint. */
@Composable
fun VoiceEnrollmentScreen(onContinue: () -> Unit) {
    VoiceprintEnrollmentScreen(onStart = onContinue)
}
