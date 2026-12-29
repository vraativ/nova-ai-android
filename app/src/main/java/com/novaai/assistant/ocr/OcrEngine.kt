package com.novaai.assistant.ocr

import android.content.Context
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
            Result.success(OcrResult(latin, hindi, combined))
        } catch (t: Throwable) {
            Result.failure(t)
        }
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
