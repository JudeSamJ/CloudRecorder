package com.cloudrecorder.phase2.ui

import android.content.Context
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.camera.core.CameraSelector
import androidx.camera.video.Quality
import androidx.camera.view.PreviewView
import com.cloudrecorder.phase2.CameraPreviewBridge
import com.cloudrecorder.phase2.EventLogger
import com.cloudrecorder.phase2.LogLevel
import com.cloudrecorder.phase2.QualityUtils
import com.cloudrecorder.phase2.RecordingService
import com.cloudrecorder.phase2.RecordingState
import com.cloudrecorder.phase2.StorageMonitor
import com.cloudrecorder.phase2.upload.CreateProjectResult
import com.cloudrecorder.phase2.upload.DriveAuthManager
import com.cloudrecorder.phase2.upload.DriveRestClient
import com.cloudrecorder.phase2.upload.UploadRepository
import com.cloudrecorder.phase2.upload.UploadStats
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun RecorderScreen(
    hasPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onSignIn: () -> Unit,
    onProjectNameChanged: (String) -> Unit,
    onLensFacingChanged: () -> Unit,
) {
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        if (!hasPermissions) onRequestPermissions()
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        if (!hasPermissions) {
            PermissionRequiredContent(onRequestPermissions)
        } else {
            val isRecording by RecordingState.isRecording.collectAsState()
            if (isRecording) {
                FullScreenRecordingView()
            } else {
                SetupContent(context, onSignIn, onProjectNameChanged, onLensFacingChanged)
            }
        }
    }
}

@Composable
private fun PermissionRequiredContent(onRequestPermissions: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Camera, microphone, and notification permissions are required to record.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRequestPermissions) { Text("Grant permissions") }
    }
}

/**
 * Full-screen live camera feed while recording, like a normal camera app — no
 * setup form, no log clutter, just the preview with minimal overlaid controls.
 * Everything else (event log, upload status, session stats) is still updating in
 * RecordingState in the background and is visible again once you stop, on
 * SetupContent's summary card.
 */
@Composable
private fun FullScreenRecordingView() {
    val elapsedMs by RecordingState.elapsedMs.collectAsState()
    val chunkCount by RecordingState.chunkCount.collectAsState()
    val freeBytes by RecordingState.freeBytes.collectAsState()
    val camera by CameraPreviewBridge.camera.collectAsState()
    val torchOn by CameraPreviewBridge.torchOn.collectAsState()
    val lensFacing by CameraPreviewBridge.lensFacing.collectAsState()
    val context = LocalContext.current

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        CameraPreview(
            modifier = Modifier.fillMaxSize(),
            mirror = lensFacing == CameraSelector.LENS_FACING_FRONT,
        )

        Row(
            modifier = Modifier.fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val elapsedSec = elapsedMs / 1000
            Text(
                "%d:%02d".format(elapsedSec / 60, elapsedSec % 60),
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                "$chunkCount chunks · ${StorageMonitor.humanReadable(freeBytes)} free",
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val hasFlash = camera?.cameraInfo?.hasFlashUnit() == true
            OutlinedButton(
                onClick = {
                    val cam = camera ?: return@OutlinedButton
                    val target = !torchOn
                    cam.cameraControl.enableTorch(target)
                    CameraPreviewBridge.torchOn.value = target
                },
                enabled = hasFlash,
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (torchOn) Color(0xFFFFC107) else Color.Transparent,
                    contentColor = if (torchOn) Color.Black else Color.White,
                ),
            ) { Text(if (torchOn) "⚡ Flash On" else "⚡ Flash") }

            // Matches the standard camera-app record/stop control: a white ring
            // with a red square inside (as opposed to a plain labeled button) --
            // instantly recognizable as "recording, tap to stop" with no text needed.
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .border(3.dp, Color.White, CircleShape)
                    .clickable { context.startForegroundService(RecordingService.stopIntent(context)) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(Color(0xFFD64545), RoundedCornerShape(6.dp)),
                )
            }
        }
    }
}

@Composable
private fun SetupContent(
    context: Context,
    onSignIn: () -> Unit,
    onProjectNameChanged: (String) -> Unit,
    onLensFacingChanged: () -> Unit,
) {
    val availableQualities by RecordingState.availableQualities.collectAsState()
    val selectedQuality by RecordingState.selectedQuality.collectAsState()
    val availableFrameRates by RecordingState.availableFrameRates.collectAsState()
    val selectedFrameRate by RecordingState.selectedFrameRate.collectAsState()
    val hasFrontCamera by RecordingState.hasFrontCamera.collectAsState()
    val selectedLensFacing by RecordingState.selectedLensFacing.collectAsState()
    val chunkInterval by RecordingState.chunkIntervalSeconds.collectAsState()
    val chunkCount by RecordingState.chunkCount.collectAsState()
    val totalBytes by RecordingState.totalBytes.collectAsState()
    val freeBytes by RecordingState.freeBytes.collectAsState()
    val logEntries by RecordingState.logEntries.collectAsState()
    val summary by RecordingState.lastSessionSummary.collectAsState()
    val projectName by RecordingState.projectName.collectAsState()
    val signedInEmail by RecordingState.signedInEmail.collectAsState()
    val isOnline by RecordingState.isOnline.collectAsState()
    val uploadStats by RecordingState.uploadStats.collectAsState()

    var showClearConfirm by remember { mutableStateOf(false) }
    var isCreatingProject by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    // freeBytes is otherwise only refreshed by RecordingService while actively
    // recording -- without this, this screen shows a stale figure (e.g. still
    // 0 B on first open, or the pre-clear value right after "Clear All Chunks")
    // until the next recording happens to update it.
    LaunchedEffect(Unit) {
        RecordingState.freeBytes.value = StorageMonitor.freeBytes(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)!!)
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
        ) {
            // Scrollable: on a shorter screen (or with the camera/quality/frame-rate
            // pickers all expanded) this content is taller than the screen. Without
            // scrolling here, everything below the fold — including Start Recording
            // itself — becomes genuinely unreachable, not just hidden a tap away.
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            ) {
                Text("CloudRecorder — Phase 3", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))

                SignInRow(signedInEmail = signedInEmail, onSignIn = onSignIn)
                Spacer(Modifier.height(8.dp))

                if (!isOnline) {
                    InfoBanner(
                        "Offline — chunks record and buffer locally as usual. They only " +
                            "upload (and the local buffer only stays small) while you're " +
                            "connected; uploads resume automatically once you're back online.",
                    )
                    Spacer(Modifier.height(8.dp))
                } else if (signedInEmail == null) {
                    InfoBanner("Not signed in — recording still works, but chunks won't upload until you sign in above.")
                    Spacer(Modifier.height(8.dp))
                }

                OutlinedTextField(
                    value = projectName,
                    onValueChange = {
                        RecordingState.projectName.value = it
                        onProjectNameChanged(it)
                    },
                    label = { Text("Project name (matches Phase 1 Drive project)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        isCreatingProject = true
                        coroutineScope.launch {
                            createNewProject(context, projectName) { isCreatingProject = false }
                        }
                    },
                    enabled = !isCreatingProject && projectName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isCreatingProject) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.size(8.dp))
                        Text("Creating...")
                    } else {
                        Text("Create New Project in Drive")
                    }
                }
                Spacer(Modifier.height(12.dp))

                QualityPicker(
                    available = QualityUtils.sortedHighestFirst(availableQualities),
                    selected = selectedQuality,
                    onSelect = { RecordingState.selectedQuality.value = it },
                )
                Spacer(Modifier.height(8.dp))
                FrameRatePicker(
                    available = availableFrameRates,
                    selected = selectedFrameRate,
                    onSelect = { RecordingState.selectedFrameRate.value = it },
                )
                Spacer(Modifier.height(8.dp))
                CameraFacingPicker(
                    hasFrontCamera = hasFrontCamera,
                    selected = selectedLensFacing,
                    onSelect = {
                        RecordingState.selectedLensFacing.value = it
                        onLensFacingChanged()
                    },
                )
                Spacer(Modifier.height(8.dp))
                ChunkIntervalPicker(
                    selected = chunkInterval,
                    onSelect = { RecordingState.chunkIntervalSeconds.value = it },
                )
                Spacer(Modifier.height(16.dp))

                StatsCard(
                    isRecording = false,
                    elapsedMs = 0L,
                    chunkCount = chunkCount,
                    totalBytes = totalBytes,
                    freeBytes = freeBytes,
                )

                Spacer(Modifier.height(8.dp))
                UploadStatsCard(uploadStats)

                Spacer(Modifier.height(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = {
                            val quality = selectedQuality ?: Quality.HD
                            context.startForegroundService(
                                RecordingService.startIntent(
                                    context, quality, selectedFrameRate, selectedLensFacing, chunkInterval, projectName,
                                ),
                            )
                        },
                        enabled = selectedQuality != null && projectName.isNotBlank(),
                    ) { Text("Start Recording") }

                    OutlinedButton(onClick = { showClearConfirm = true }) { Text("Clear All Chunks") }
                }

                summary?.let {
                    Spacer(Modifier.height(12.dp))
                    SummaryCard(it.totalChunks, it.totalBytes, it.totalDurationMs, it.stoppedReason)
                }
            }

            Spacer(Modifier.height(16.dp))
            Text("Event Log", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            LogList(
                entries = logEntries.map { it.formatted() to it.level },
                modifier = Modifier.height(160.dp),
            )
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear all recorded chunks?") },
            text = { Text("This deletes every chunk file from all sessions on this device. This cannot be undone.") },
            confirmButton = {
                Button(onClick = {
                    clearAllChunks(context)
                    showClearConfirm = false
                }) { Text("Delete") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            },
        )
    }
}

/**
 * Live feed from RecordingService's camera binding, attached via CameraPreviewBridge.
 * Recording itself runs entirely in the service regardless of whether this is ever
 * shown — this just gives the Preview use case a Surface to render into while the
 * Activity is visible; nothing here affects background recording reliability.
 *
 * [mirror] flips the on-screen preview horizontally for the front camera — the
 * universal selfie-view convention (what you see matches what you'd see in a
 * mirror, not what ends up in the recorded file, which is never flipped).
 */
@Composable
private fun CameraPreview(modifier: Modifier = Modifier, mirror: Boolean = false) {
    val previewUseCase by CameraPreviewBridge.preview.collectAsState()
    val context = LocalContext.current
    val previewView = remember {
        PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.PERFORMANCE }
    }

    AndroidView(
        modifier = if (mirror) modifier.graphicsLayer(scaleX = -1f) else modifier,
        factory = { previewView },
    )

    LaunchedEffect(previewUseCase) {
        previewUseCase?.setSurfaceProvider(previewView.surfaceProvider)
    }

    DisposableEffect(Unit) {
        onDispose { previewUseCase?.setSurfaceProvider(null) }
    }
}

private suspend fun createNewProject(context: Context, projectName: String, onDone: () -> Unit) {
    try {
        val accessToken = DriveAuthManager.getAccessToken(context)
        when (val result = DriveRestClient.createProjectStructure(accessToken, projectName)) {
            is CreateProjectResult.Created -> {
                Toast.makeText(context, "Created project '$projectName' in Drive", Toast.LENGTH_SHORT).show()
                EventLogger.log(LogLevel.INFO, "Created new project '$projectName' in Drive (folder id=${result.projectFolderId})")
            }
            CreateProjectResult.AlreadyExists -> {
                Toast.makeText(context, "Project '$projectName' already exists", Toast.LENGTH_SHORT).show()
                EventLogger.log(LogLevel.WARN, "Create project: '$projectName' already exists in Drive")
            }
        }
    } catch (e: DriveAuthManager.NotSignedInException) {
        Toast.makeText(context, "Sign in with Google first", Toast.LENGTH_SHORT).show()
        EventLogger.log(LogLevel.ERROR, "Create project failed: not signed in")
    } catch (e: DriveAuthManager.RecoverableAuthException) {
        Toast.makeText(context, "Needs re-authentication — sign in again", Toast.LENGTH_SHORT).show()
        EventLogger.log(LogLevel.ERROR, "Create project failed: needs re-authentication")
    } catch (e: Exception) {
        Toast.makeText(context, "Create project failed: ${e.message}", Toast.LENGTH_LONG).show()
        EventLogger.log(LogLevel.ERROR, "Create project '$projectName' failed: ${e.message}")
    } finally {
        onDone()
    }
}

private fun clearAllChunks(context: Context) {
    val moviesDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)!!
    val root = File(moviesDir, "sessions")
    val deletedCleanly = root.deleteRecursively()
    if (!deletedCleanly) {
        EventLogger.log(LogLevel.WARN, "Some chunk files could not be deleted (may be locked by an in-progress upload) — free storage may not fully reflect this clear")
    }
    UploadRepository.getInstance(context).clearAll()
    RecordingState.chunkCount.value = 0
    RecordingState.totalBytes.value = 0L
    RecordingState.lastSessionSummary.value = null
    RecordingState.logEntries.value = emptyList()
    RecordingState.freeBytes.value = StorageMonitor.freeBytes(moviesDir)
    EventLogger.log(LogLevel.INFO, "Cleared all recorded chunks and upload queue from device storage")
}

@Composable
private fun SignInRow(signedInEmail: String?, onSignIn: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (signedInEmail != null) {
            Text("Signed in as $signedInEmail", style = MaterialTheme.typography.bodySmall)
        } else {
            OutlinedButton(onClick = onSignIn) { Text("Sign in with Google") }
        }
    }
}

@Composable
private fun InfoBanner(text: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Composable
private fun UploadStatsCard(stats: UploadStats) {
    val context = LocalContext.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Upload status", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text("Recorded: ${stats.recorded}   Uploaded: ${stats.uploaded}")
            Text("Uploading: ${stats.uploading}   Pending: ${stats.pending}   Failed: ${stats.failed}")
            Text("Local buffer (not yet uploaded): ${StorageMonitor.humanReadable(stats.localBufferBytes)}")
            if (stats.failed > 0) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { UploadRepository.getInstance(context).retryAllFailed() }) {
                    Text("Retry ${stats.failed} failed chunk(s)")
                }
            }
        }
    }
}

@Composable
private fun QualityPicker(available: List<Quality>, selected: Quality?, onSelect: (Quality) -> Unit) {
    Column {
        Text("Quality (detected on this device)", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        if (available.isEmpty()) {
            Text("Detecting supported qualities...", style = MaterialTheme.typography.bodySmall)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                available.forEach { quality ->
                    FilterChip(
                        selected = quality == selected,
                        onClick = { onSelect(quality) },
                        label = { Text(QualityUtils.name(quality)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FrameRatePicker(available: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Column {
        Text("Frame rate (detected on this device)", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            available.forEach { fps ->
                FilterChip(
                    selected = fps == selected,
                    onClick = { onSelect(fps) },
                    label = { Text("${fps}fps") },
                )
            }
        }
    }
}

@Composable
private fun CameraFacingPicker(hasFrontCamera: Boolean, selected: Int, onSelect: (Int) -> Unit) {
    Column {
        Text("Camera", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = selected == CameraSelector.LENS_FACING_BACK,
                onClick = { onSelect(CameraSelector.LENS_FACING_BACK) },
                label = { Text("Back") },
            )
            FilterChip(
                selected = selected == CameraSelector.LENS_FACING_FRONT,
                onClick = { onSelect(CameraSelector.LENS_FACING_FRONT) },
                enabled = hasFrontCamera,
                label = { Text(if (hasFrontCamera) "Front" else "Front (unavailable)") },
            )
        }
    }
}

@Composable
private fun ChunkIntervalPicker(selected: Int, onSelect: (Int) -> Unit) {
    Column {
        Text("Chunk length", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(5, 8, 10).forEach { seconds ->
                FilterChip(
                    selected = seconds == selected,
                    onClick = { onSelect(seconds) },
                    label = { Text("${seconds}s") },
                )
            }
        }
    }
}

@Composable
private fun StatsCard(
    isRecording: Boolean,
    elapsedMs: Long,
    chunkCount: Int,
    totalBytes: Long,
    freeBytes: Long,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            val elapsedSec = elapsedMs / 1000
            Text(
                if (isRecording) "Recording: ${elapsedSec / 60}m ${elapsedSec % 60}s" else "Not recording",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text("Chunks written: $chunkCount")
            Text("Total size: ${StorageMonitor.humanReadable(totalBytes)}")
            Text("Free storage: ${StorageMonitor.humanReadable(freeBytes)}")
        }
    }
}

@Composable
private fun SummaryCard(chunks: Int, bytes: Long, durationMs: Long, reason: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Last session summary", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text("Chunks: $chunks")
            Text("Total size: ${StorageMonitor.humanReadable(bytes)}")
            Text("Duration: ${durationMs / 1000}s")
            Text("Stopped reason: $reason")
        }
    }
}

@Composable
private fun LogList(entries: List<Pair<String, LogLevel>>, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    LaunchedEffect(entries.size) {
        if (entries.isNotEmpty()) listState.animateScrollToItem(entries.size - 1)
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        items(entries) { (text, level) ->
            val color = when (level) {
                LogLevel.ERROR -> Color(0xFFB00020)
                LogLevel.WARN -> Color(0xFFB26A00)
                LogLevel.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(
                text,
                color = color,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            )
        }
    }
}
