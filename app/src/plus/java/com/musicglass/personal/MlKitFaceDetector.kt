package com.musicglass.personal

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Riff+ on-device ML Kit face detector (review 6.4, owner answer #4).
 * Lives exclusively in `app/src/plus` so Riff keeps zero ML Kit size overhead.
 * Falls back safely to [detectFacesPlatform] when running on JVM/Robolectric without native ML Kit libraries.
 */
internal suspend fun detectFacesMlKit(bitmap: Bitmap): List<NormalizedFaceBox> {
    if (bitmap.width < 2 || bitmap.height < 2) return emptyList()
    return try {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setMinFaceSize(.08f)
            .build()
        val client = FaceDetection.getClient(options)
        val input = InputImage.fromBitmap(bitmap, 0)
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { runCatching { client.close() } }
            client.process(input)
                .addOnSuccessListener { faces ->
                    runCatching { client.close() }
                    val w = bitmap.width.toFloat().coerceAtLeast(1f)
                    val h = bitmap.height.toFloat().coerceAtLeast(1f)
                    val boxes = faces.map { face ->
                        val b = face.boundingBox
                        NormalizedFaceBox(
                            left = (b.left / w).coerceIn(0f, 1f),
                            top = (b.top / h).coerceIn(0f, 1f),
                            right = (b.right / w).coerceIn(0f, 1f),
                            bottom = (b.bottom / h).coerceIn(0f, 1f),
                        )
                    }
                    if (cont.isActive) cont.resume(boxes)
                }
                .addOnFailureListener {
                    runCatching { client.close() }
                    if (cont.isActive) cont.resume(detectFacesPlatform(bitmap))
                }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        detectFacesPlatform(bitmap)
    }
}
