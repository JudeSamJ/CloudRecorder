package com.cloudrecorder.phase2

import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector

/**
 * Small shared helpers so "which camera" is expressed once as a
 * CameraSelector.LENS_FACING_* constant (the value RecordingState stores and the
 * Intent extra carries) and mapped to the actual CameraX selector/CameraInfo in
 * exactly one place, rather than duplicating an if/else at every call site.
 */
fun cameraSelectorFor(lensFacing: Int): CameraSelector =
    if (lensFacing == CameraSelector.LENS_FACING_FRONT) CameraSelector.DEFAULT_FRONT_CAMERA
    else CameraSelector.DEFAULT_BACK_CAMERA

fun findCameraInfo(lensFacing: Int, availableCameraInfos: List<CameraInfo>): CameraInfo? =
    cameraSelectorFor(lensFacing).filter(availableCameraInfos).firstOrNull()

fun lensFacingLabel(lensFacing: Int): String =
    if (lensFacing == CameraSelector.LENS_FACING_FRONT) "front" else "back"
