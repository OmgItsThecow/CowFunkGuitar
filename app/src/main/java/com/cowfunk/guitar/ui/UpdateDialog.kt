package com.cowfunk.guitar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.cowfunk.guitar.update.ReleaseUpdateInfo

@Composable
fun UpdateDialog(
    currentVersion: String,
    updateInfo: ReleaseUpdateInfo,
    isDownloading: Boolean,
    downloadProgress: Float,
    downloadDetail: String?,
    autoCheckEnabled: Boolean,
    onToggleAutoCheck: (Boolean) -> Unit,
    onDownloadAndInstall: () -> Unit,
    onSkipVersion: () -> Unit,
    onOpenReleasePage: () -> Unit,
    onDismiss: () -> Unit
) {
    val bgCard = Color(0xFF151922)
    val bgWell = Color(0xFF0D1015)
    val border = Color(0xFF252C3A)
    val amber = Color(0xFFF5A623)
    val textPrimary = Color(0xFFF2F5FA)
    val textMuted = Color(0xFF8B95A8)

    Dialog(onDismissRequest = { if (!isDownloading) onDismiss() }) {
        Surface(
            color = bgCard,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, border, RoundedCornerShape(14.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "UPDATE AVAILABLE",
                        color = textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        text = "v$currentVersion  →  v${updateInfo.version}",
                        color = amber,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }

                HorizontalDivider(color = border)

                if (updateInfo.notes.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 150.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(bgWell)
                            .border(1.dp, border, RoundedCornerShape(8.dp))
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = updateInfo.notes.trim(),
                            color = textMuted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }

                if (updateInfo.assetName != null) {
                    val mb = updateInfo.assetSizeBytes / (1024.0 * 1024.0)
                    Text(
                        text = if (mb > 0.1) "APK: ${updateInfo.assetName} (${"%.1f".format(mb)} MB)"
                        else "APK: ${updateInfo.assetName}",
                        color = textMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                if (isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { downloadProgress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = amber,
                            trackColor = bgWell
                        )
                        Text(
                            text = downloadDetail ?: "Downloading update...",
                            color = amber,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Checkbox(
                            checked = autoCheckEnabled,
                            onCheckedChange = onToggleAutoCheck,
                            colors = CheckboxDefaults.colors(
                                checkedColor = amber,
                                uncheckedColor = textMuted
                            )
                        )
                        Text(
                            text = "Auto-check on startup",
                            color = textMuted,
                            fontSize = 12.sp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onSkipVersion) {
                            Text("Skip", color = textMuted, fontSize = 12.sp)
                        }
                        TextButton(onClick = onOpenReleasePage) {
                            Text("GitHub", color = textMuted, fontSize = 12.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(amber)
                                .clickable(onClick = onDownloadAndInstall)
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = if (updateInfo.downloadUrl != null) "Install" else "Download",
                                color = bgWell,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }
}
