package com.novaai.assistant.ocr

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class OcrResult(
    val latinText: String,
    val devanagariText: String,
    val combinedText: String
)

/**
 * Offline on-device OCR supporting both Latin (English) and Devanagari (Hindi) scripts via ML Kit.
 * Supports both picked image URIs and live screen Bitmaps (from AccessibilityService.takeScreenshot).
 */
class OcrEngine(private val context: Context) {
    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    private val devanagariRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    suspend fun recognizeFromUri(uri: Uri): Result<OcrResult> {
        return try {
            val image = InputImage.fromFilePath(context, uri)
            Result.success(processImage(image))
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun recognizeBitmap(bitmap: Bitmap): Result<OcrResult> {
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            Result.success(processImage(image))
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private suspend fun processImage(image: InputImage): OcrResult {
        val latin = runRecognizer(latinRecognizer, image)
        val hindi = runRecognizer(devanagariRecognizer, image)
        val combined = buildString {
            if (latin.isNotBlank()) {
                appendLine("— English / Latin —")
                appendLine(latin.trim())
            }
            if (hindi.isNotBlank() && hindi.trim() != latin.trim()) {
                if (isNotEmpty()) appendLine()
                appendLine("— Hindi / Devanagari —")
                appendLine(hindi.trim())
            }
        }.trim().ifEmpty { "No readable text detected in this image." }
        return OcrResult(latin, hindi, combined)
    }

    private suspend fun runRecognizer(
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
        image: InputImage
    ): String = suspendCancellableCoroutine { cont ->
        recognizer.process(image)
            .addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result.text.orEmpty())
            }
            .addOnFailureListener {
                if (cont.isActive) cont.resume("")
            }
    }
}
