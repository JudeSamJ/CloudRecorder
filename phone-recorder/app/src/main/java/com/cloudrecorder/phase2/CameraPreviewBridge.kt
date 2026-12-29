package com.cloudrecorder.phase2

import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Hands the live CameraX Preview use case and Camera handle from RecordingService
 * (which owns the camera binding, since recording must survive the Activity being
 * backgrounded) to whatever UI wants to display/control it. The service sets these
 * when it binds the camera and clears them when it unbinds; the UI attaches/detaches
 * a PreviewView's SurfaceProvider whenever it's visible, and can toggle torch via
 * the Camera handle. Recording itself never depends on whether anything is attached
 * here — an unconsumed Preview use case just has no frames rendered anywhere, it
 * doesn't affect VideoCapture on the same session.
 */
object CameraPreviewBridge {
    val preview = MutableStateFlow<Preview?>(null)
    val camera = MutableStateFlow<Camera?>(null)
    val torchOn = MutableStateFlow(false)
    // Which camera the currently-bound preview is actually showing, so the UI can
    // mirror the on-screen preview for the front camera (the universal selfie-view
    // convention) without needing to separately track what RecordingService chose.
    val lensFacing = MutableStateFlow(CameraSelector.LENS_FACING_BACK)
}

