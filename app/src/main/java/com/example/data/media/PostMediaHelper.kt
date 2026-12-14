package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PreparedPostMedia(
    val mediaType: String,
    val mediaUrl: String,
    val mediaThumbnail: String? = null,
    val videoDurationSec: Long = 0L
)

object PostMediaHelper {
    private const val MAX_IMAGE_DIM = 960
    private const val MAX_IMAGE_BYTES = 240_000
    private const val MAX_THUMB_DIM = 600
    private const val MAX_THUMB_BYTES = 85_000
    private const val MAX_VIDEO_BYTES = 40L * 1024L * 1024L

    suspend fun prepareMedia(
        context: Context,
        uri: Uri,
        forceVideo: Boolean? = null
    ): Result<PreparedPostMedia> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri)?.lowercase().orEmpty()
            val isVideo = forceVideo ?: mimeType.startsWith("video/")

            if (isVideo) {
                prepareVideo(context, uri)
            } else {
                prepareImage(context, uri)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun prepareImage(context: Context, uri: Uri): Result<PreparedPostMedia> {
        val resolver = context.contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: return Result.failure(IllegalStateException("Could not open selected image."))

        val sampleSize = calculateInSampleSize(
            width = boundsOpts.outWidth,
            height = boundsOpts.outHeight,
            reqMaxDim = MAX_IMAGE_DIM
        )
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return Result.failure(IllegalStateException("Could not decode selected image."))

        val scaled = scaleDownBitmap(decoded, MAX_IMAGE_DIM)
        if (scaled !== decoded) decoded.recycle()

        val jpegBytes = compressToLimit(scaled, MAX_IMAGE_BYTES)
        scaled.recycle()

        if (jpegBytes.size > 320_000) {
            return Result.failure(IllegalArgumentException("Image is too large even after compression."))
        }
        val base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        return Result.success(
            PreparedPostMedia(
                mediaType = "image",
                mediaUrl = "data:image/jpeg;base64,$base64"
            )
        )
    }

    private fun prepareVideo(context: Context, uri: Uri): Result<PreparedPostMedia> {
        val resolver = context.contentResolver
        val mediaDir = File(context.filesDir, "post_media").apply { mkdirs() }
        val destFile = File(mediaDir, "vid_${UUID.randomUUID()}.mp4")

        var totalBytes = 0L
        resolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { output ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    totalBytes += read
                    if (totalBytes > MAX_VIDEO_BYTES) {
                        destFile.delete()
                        return Result.failure(IllegalArgumentException("Video must be 40 MB or smaller."))
                    }
                    output.write(buffer, 0, read)
                }
            }
        } ?: return Result.failure(IllegalStateException("Could not open selected video."))

        if (totalBytes <= 0L) {
            destFile.delete()
            return Result.failure(IllegalStateException("Selected video is empty."))
        }

        var durationSec = 0L
        var thumbDataUri: String? = null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(destFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            durationSec = (durationMs / 1000L).coerceIn(0L, 7200L)

            val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            if (frame != null) {
                val scaledThumb = scaleDownBitmap(frame, MAX_THUMB_DIM)
                if (scaledThumb !== frame) frame.recycle()
                val thumbBytes = compressToLimit(scaledThumb, MAX_THUMB_BYTES)
                scaledThumb.recycle()
                thumbDataUri = "data:image/jpeg;base64," +
                    Base64.encodeToString(thumbBytes, Base64.NO_WRAP)
            }
        } catch (_: Exception) {
            // Thumbnail extraction is best-effort; playback still works from destFile
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        return Result.success(
            PreparedPostMedia(
                mediaType = "video",
                mediaUrl = Uri.fromFile(destFile).toString(),
                mediaThumbnail = thumbDataUri,
                videoDurationSec = durationSec
            )
        )
    }

    fun decodeDataUriBytes(url: String?): ByteArray? {
        if (url.isNullOrBlank() || !url.startsWith("data:image/")) return null
        val idx = url.indexOf("base64,")
        if (idx < 0) return null
        val raw = url.substring(idx + "base64,".length)
        return try {
            Base64.decode(raw, Base64.DEFAULT)
        } catch (_: Exception) {
            null
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqMaxDim: Int): Int {
        var inSampleSize = 1
        val maxSide = maxOf(width, height)
        if (maxSide > reqMaxDim) {
            var half = maxSide / 2
            while (half / inSampleSize >= reqMaxDim) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun scaleDownBitmap(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / w.toFloat(), maxDim.toFloat() / h.toFloat())
        val targetW = (w * ratio).toInt().coerceAtLeast(1)
        val targetH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun compressToLimit(bitmap: Bitmap, maxBytes: Int): ByteArray {
        var quality = 82
        var bytes: ByteArray
        do {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            bytes = out.toByteArray()
            quality -= 12
        } while (bytes.size > maxBytes && quality >= 34)
        return bytes
    }
}
