package com.example.suboptimizer

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import java.io.IOException
import java.time.LocalDate
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

internal suspend fun readWowBenefitCapture(context: Context, uri: Uri, today: LocalDate): WowBenefitCapture? {
    val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }
    return TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()).use { recognizer ->
        val text = suspendCancellableCoroutine<String> { continuation ->
            recognizer.process(image).addOnCompleteListener { task ->
                when {
                    task.isSuccessful -> continuation.resume(task.result.text)
                    task.isCanceled -> continuation.cancel()
                    else -> continuation.resumeWithException(task.exception ?: IOException("Text recognition failed"))
                }
            }
        }
        parseWowBenefitCapture(text, today)
    }
}
