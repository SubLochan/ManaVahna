package com.manavahana.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrExtractionResult(
    val fullText: String,
    val orderedLines: List<String>
)

object ImageTextExtractor {
    private const val TAG = "ImageTextExtractor"
    private const val MAX_IMAGE_DIMENSION = 2048

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun extractTextFromUri(context: Context, uri: Uri): OcrExtractionResult {
        val bitmap = withContext(Dispatchers.IO) {
            decodeScaledBitmap(context, uri)
        } ?: throw IllegalStateException("Unable to decode selected image.")

        return runOcrOnBitmap(bitmap)
    }

    /**
     * Supports both image URIs and PDF document URIs (renders page 0 of PDF for OCR).
     */
    suspend fun extractTextFromDocumentUri(context: Context, uri: Uri): OcrExtractionResult {
        val mimeType = try {
            context.contentResolver.getType(uri)
        } catch (_: Exception) {
            null
        }
        val isPdf = mimeType?.contains("pdf", ignoreCase = true) == true ||
            uri.toString().lowercase().endsWith(".pdf")

        val bitmap = withContext(Dispatchers.IO) {
            if (isPdf) {
                renderPdfFirstPageBitmap(context, uri)
            } else {
                decodeScaledBitmap(context, uri)
            }
        } ?: throw IllegalStateException("Unable to decode selected document.")

        return runOcrOnBitmap(bitmap)
    }

    private suspend fun runOcrOnBitmap(bitmap: Bitmap): OcrExtractionResult {
        return try {
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            val visionText = recognizeText(inputImage)
            val orderedLines = reconstructLogicalLines(visionText)
            OcrExtractionResult(
                fullText = visionText.text.trim(),
                orderedLines = orderedLines
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "ML Kit OCR failed", e)
            throw e
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    private suspend fun recognizeText(inputImage: InputImage): Text =
        suspendCancellableCoroutine { cont ->
            recognizer.process(inputImage)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { e ->
                    if (cont.isActive) cont.resumeWithException(e)
                }
        }

    /**
     * Reconstructs lines top-to-bottom and left-to-right so split columns on receipts
     * (e.g. label on the left, value on the right) merge onto the same logical line
     * without tall headers/logos swallowing multiple adjacent lines.
     */
    internal fun reconstructLogicalLines(visionText: Text): List<String> {
        val rawLines = visionText.textBlocks.flatMap { it.lines }
        if (rawLines.isEmpty()) {
            return visionText.text.split('\n').map { it.trim() }.filter { it.isNotBlank() }
        }

        val withBoxes = rawLines.mapNotNull { line ->
            val box = line.boundingBox
            val txt = line.text.trim()
            if (txt.isBlank()) null else Triple(txt, box?.top ?: 0, box)
        }

        if (withBoxes.isEmpty()) return emptyList()

        val sorted = withBoxes.sortedWith(
            compareBy<Triple<String, Int, android.graphics.Rect?>> { it.second }
                .thenBy { it.third?.left ?: 0 }
        )

        val mergedLines = mutableListOf<String>()
        var currentRow = mutableListOf<Triple<String, Int, android.graphics.Rect?>>()

        for (item in sorted) {
            if (currentRow.isEmpty()) {
                currentRow.add(item)
            } else {
                val anchorBox = currentRow.first().third
                val itemBox = item.third
                val anchorCenterY = anchorBox?.centerY() ?: item.second
                val itemCenterY = itemBox?.centerY() ?: item.second
                val anchorH = anchorBox?.height() ?: 24
                val itemH = itemBox?.height() ?: anchorH
                val lineHeight = minOf(anchorH, itemH).coerceAtLeast(14)

                if (kotlin.math.abs(itemCenterY - anchorCenterY) <= (lineHeight * 0.65f)) {
                    currentRow.add(item)
                } else {
                    mergedLines.add(
                        currentRow.sortedBy { it.third?.left ?: 0 }.joinToString(" ") { it.first }
                    )
                    currentRow = mutableListOf(item)
                }
            }
        }
        if (currentRow.isNotEmpty()) {
            mergedLines.add(
                currentRow.sortedBy { it.third?.left ?: 0 }.joinToString(" ") { it.first }
            )
        }

        return mergedLines
    }

    private fun renderPdfFirstPageBitmap(context: Context, uri: Uri): Bitmap? {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
            renderer = PdfRenderer(pfd)
            if (renderer.pageCount <= 0) return null
            renderer.openPage(0).use { page ->
                val targetWidth = 1600
                val scale = (targetWidth.toFloat() / page.width.coerceAtLeast(1)).coerceIn(1f, 3f)
                val w = (page.width * scale).toInt().coerceAtLeast(1)
                val h = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to render PDF for OCR: $uri", e)
            null
        } finally {
            try {
                renderer?.close()
            } catch (_: Exception) {
            }
            try {
                pfd?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val w = info.size.width
                    val h = info.size.height
                    val maxSide = maxOf(w, h)
                    if (maxSide > MAX_IMAGE_DIMENSION) {
                        val scale = MAX_IMAGE_DIMENSION.toFloat() / maxSide.toFloat()
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1)
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                val exifRotation = readExifRotationDegrees(context, uri)
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                val maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
                var sampleSize = 1
                while (maxSide / sampleSize > MAX_IMAGE_DIMENSION) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return null

                if (exifRotation != 0) {
                    val matrix = Matrix().apply { postRotate(exifRotation.toFloat()) }
                    val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                    if (rotated != decoded && !decoded.isRecycled) {
                        decoded.recycle()
                    }
                    rotated
                } else {
                    decoded
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode image from URI: $uri", e)
            null
        }
    }

    private fun readExifRotationDegrees(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (_: Exception) {
            0
        }
    }
}
