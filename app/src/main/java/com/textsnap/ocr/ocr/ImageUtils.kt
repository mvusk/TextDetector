package com.textsnap.ocr.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

data class ImageLoadResult(
    val bitmap: Bitmap?,
    val errorDetail: String? = null
)

object ImageUtils {

    /**
     * Loads a bitmap from a content/file URI robustly:
     * 1. Copies the stream once into a temporary local file so one-shot / cloud /
     *    shared URIs never fail on multiple openInputStream() calls.
     * 2. Uses ImageDecoder on Android 9+ (supports JPEG, PNG, WebP, HEIC/HEIF, AVIF,
     *    and handles EXIF orientation automatically).
     * 3. Falls back to BitmapFactory + ExifInterface on older devices or decode fallback.
     * 4. Always outputs a software-backed ARGB_8888 Bitmap compatible with ML Kit.
     */
    fun loadBitmapFromUri(
        context: Context,
        uri: Uri,
        maxDimension: Int = 2048
    ): ImageLoadResult {
        var tempFile: File? = null
        return try {
            val sourceFile = when (uri.scheme) {
                "file" -> uri.path?.let { File(it) }?.takeIf { it.exists() && it.length() > 0 }
                else -> null
            } ?: run {
                val cacheDir = File(context.cacheDir, "scans").apply { mkdirs() }
                val copied = File(cacheDir, "import_${System.currentTimeMillis()}.tmp")
                tempFile = copied

                val copiedBytes = context.contentResolver.openInputStream(uri)?.use { input ->
                    copied.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: return ImageLoadResult(
                    bitmap = null,
                    errorDetail = "Could not read the selected image stream."
                )

                if (copiedBytes <= 0L || copied.length() <= 0L) {
                    return ImageLoadResult(
                        bitmap = null,
                        errorDetail = "The selected image appears to be empty."
                    )
                }
                copied
            }

            loadBitmapFromFile(sourceFile, maxDimension)
        } catch (e: SecurityException) {
            ImageLoadResult(
                bitmap = null,
                errorDetail = "Permission denied while opening the image."
            )
        } catch (e: Exception) {
            ImageLoadResult(
                bitmap = null,
                errorDetail = "Could not open image: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
        } finally {
            tempFile?.delete()
        }
    }

    fun loadBitmapFromFile(
        file: File,
        maxDimension: Int = 2048
    ): ImageLoadResult {
        if (!file.exists() || file.length() == 0L) {
            return ImageLoadResult(
                bitmap = null,
                errorDetail = "Image file is missing or empty."
            )
        }

        // Preferred path on Android 9+: handles HEIC, HEIF, AVIF, WebP, PNG, JPEG + EXIF rotation
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val source = ImageDecoder.createSource(file)
                val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false

                    val width = info.size.width
                    val height = info.size.height
                    val largest = max(width, height)
                    if (largest > maxDimension && largest > 0) {
                        val scale = maxDimension.toFloat() / largest.toFloat()
                        decoder.setTargetSize(
                            (width * scale).roundToInt().coerceAtLeast(1),
                            (height * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
                val softwareBitmap = if (decoded.config != Bitmap.Config.ARGB_8888) {
                    decoded.copy(Bitmap.Config.ARGB_8888, false).also {
                        if (it !== decoded) decoded.recycle()
                    }
                } else {
                    decoded
                }
                return ImageLoadResult(bitmap = softwareBitmap)
            } catch (_: Exception) {
                // Fall through to BitmapFactory fallback
            }
        }

        // Fallback path using BitmapFactory + ExifInterface
        return try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, boundsOptions)

            val largest = max(boundsOptions.outWidth, boundsOptions.outHeight)
            var sampleSize = 1
            if (largest > 0) {
                while (largest / sampleSize > maxDimension) {
                    sampleSize *= 2
                }
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }

            val rawBitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
                ?: return ImageLoadResult(
                    bitmap = null,
                    errorDetail = "Unsupported or corrupted image format."
                )

            val rotationDegrees = readExifRotation(file)
            val finalBitmap = if (rotationDegrees != 0f) {
                rotateBitmap(rawBitmap, rotationDegrees)
            } else {
                rawBitmap
            }
            ImageLoadResult(bitmap = finalBitmap)
        } catch (e: Exception) {
            ImageLoadResult(
                bitmap = null,
                errorDetail = "Failed to decode image: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
        }
    }

    private fun readExifRotation(file: File): Float {
        return try {
            val exif = ExifInterface(file.absolutePath)
            when (
                exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            ) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (_: Exception) {
            0f
        }
    }

    fun rotateBitmap(source: Bitmap, degrees: Float): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(
            source,
            0,
            0,
            source.width,
            source.height,
            matrix,
            true
        )
        if (rotated !== source) {
            source.recycle()
        }
        return rotated
    }

    fun createTempImageFile(context: Context): File {
        val dir = File(context.cacheDir, "scans").apply { mkdirs() }
        return File(dir, "scan_${System.currentTimeMillis()}.jpg")
    }
}
