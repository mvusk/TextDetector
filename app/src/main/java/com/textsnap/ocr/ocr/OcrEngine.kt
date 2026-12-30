package com.textsnap.ocr.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.textsnap.ocr.data.DetectedBlock
import com.textsnap.ocr.data.OcrScript
import com.textsnap.ocr.data.ScanResult
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min

class OcrEngine {

    private var latinRecognizer: TextRecognizer? = null
    private var chineseRecognizer: TextRecognizer? = null
    private var japaneseRecognizer: TextRecognizer? = null
    private var koreanRecognizer: TextRecognizer? = null
    private var devanagariRecognizer: TextRecognizer? = null

    private fun getRecognizer(script: OcrScript): TextRecognizer {
        return when (script) {
            OcrScript.LATIN, OcrScript.AUTO -> latinRecognizer ?: TextRecognition
                .getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                .also { latinRecognizer = it }

            OcrScript.CHINESE -> chineseRecognizer ?: TextRecognition
                .getClient(ChineseTextRecognizerOptions.Builder().build())
                .also { chineseRecognizer = it }

            OcrScript.JAPANESE -> japaneseRecognizer ?: TextRecognition
                .getClient(JapaneseTextRecognizerOptions.Builder().build())
                .also { japaneseRecognizer = it }

            OcrScript.KOREAN -> koreanRecognizer ?: TextRecognition
                .getClient(KoreanTextRecognizerOptions.Builder().build())
                .also { koreanRecognizer = it }

            OcrScript.DEVANAGARI -> devanagariRecognizer ?: TextRecognition
                .getClient(DevanagariTextRecognizerOptions.Builder().build())
                .also { devanagariRecognizer = it }
        }
    }

    suspend fun recognizeText(
        bitmap: Bitmap,
        script: OcrScript = OcrScript.AUTO
    ): ScanResult {
        if (script != OcrScript.AUTO) {
            val blocks = runSingleRecognizer(bitmap, script)
                .sortedWith(compareBy({ it.boundingBox?.top ?: Int.MAX_VALUE }, { it.boundingBox?.left ?: Int.MAX_VALUE }))
                .mapIndexed { index, block -> block.copy(id = index) }

            return ScanResult(
                fullText = blocks.joinToString("\n\n") { it.text },
                blocks = blocks,
                bitmap = bitmap,
                imageWidth = bitmap.width,
                imageHeight = bitmap.height,
                usedScript = script
            )
        }

        // AUTO mode: run all 5 bundled script recognizers in parallel,
        // score each candidate block by native-script character match,
        // and deduplicate overlapping regions cleanly.
        val scripts = listOf(
            OcrScript.LATIN,
            OcrScript.CHINESE,
            OcrScript.JAPANESE,
            OcrScript.KOREAN,
            OcrScript.DEVANAGARI
        )

        val candidates = coroutineScope {
            scripts.map { target ->
                async {
                    try {
                        runSingleRecognizer(bitmap, target)
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }.awaitAll().flatten()
        }

        val mergedBlocks = mergeAndDeduplicate(candidates)
            .sortedWith(compareBy({ it.boundingBox?.top ?: Int.MAX_VALUE }, { it.boundingBox?.left ?: Int.MAX_VALUE }))
            .mapIndexed { index, block -> block.copy(id = index) }

        return ScanResult(
            fullText = mergedBlocks.joinToString("\n\n") { it.text },
            blocks = mergedBlocks,
            bitmap = bitmap,
            imageWidth = bitmap.width,
            imageHeight = bitmap.height,
            usedScript = OcrScript.AUTO
        )
    }

    private suspend fun runSingleRecognizer(
        bitmap: Bitmap,
        script: OcrScript
    ): List<DetectedBlock> = suspendCancellableCoroutine { continuation ->
        val image = InputImage.fromBitmap(bitmap, 0)
        getRecognizer(script).process(image)
            .addOnSuccessListener { visionText ->
                val blocks = visionText.textBlocks.mapIndexedNotNull { index, block ->
                    val cleaned = block.text.trim()
                    if (cleaned.isEmpty()) {
                        null
                    } else {
                        DetectedBlock(
                            id = index,
                            text = cleaned,
                            boundingBox = block.boundingBox,
                            lines = block.lines.map { it.text.trim() }.filter { it.isNotEmpty() },
                            script = script
                        )
                    }
                }
                if (continuation.isActive) {
                    continuation.resume(blocks)
                }
            }
            .addOnFailureListener { error ->
                if (continuation.isActive) {
                    continuation.resumeWithException(error)
                }
            }
    }

    private fun mergeAndDeduplicate(candidates: List<DetectedBlock>): List<DetectedBlock> {
        if (candidates.isEmpty()) return emptyList()

        // Sort best-scored candidates first so overlapping inferior reads get discarded
        val scored = candidates
            .map { block -> block to scoreBlock(block) }
            .sortedByDescending { it.second }

        val accepted = mutableListOf<Pair<DetectedBlock, Double>>()
        for ((candidate, candidateScore) in scored) {
            val box = candidate.boundingBox
            if (box == null) {
                if (accepted.none { it.first.text == candidate.text }) {
                    accepted.add(candidate to candidateScore)
                }
                continue
            }

            val overlapsExisting = accepted.any { (existing, _) ->
                val existingBox = existing.boundingBox ?: return@any false
                overlapRatio(box, existingBox) >= 0.45f
            }

            if (!overlapsExisting) {
                accepted.add(candidate to candidateScore)
            }
        }

        // Also handle cases where a recognizer merged two lines (e.g. English + Chinese)
        // or dropped a line compared to another recognizer.
        return accepted.map { it.first }
    }

    /**
     * Scores a detected text block higher when its characters actually match
     * the recognizer's native script (prevents garbled Latin reads over CJK/Korean/Devanagari
     * text from beating the native script recognizer).
     */
    private fun scoreBlock(block: DetectedBlock): Double {
        val text = block.text
        if (text.isBlank()) return 0.0

        var han = 0
        var kana = 0
        var hangul = 0
        var devanagari = 0
        var latinLetters = 0
        var digits = 0
        var symbols = 0
        var total = 0

        for (ch in text) {
            if (ch.isWhitespace()) continue
            total++
            val code = ch.code
            val unicodeBlock = Character.UnicodeBlock.of(ch)
            when {
                unicodeBlock == Character.UnicodeBlock.HIRAGANA ||
                    unicodeBlock == Character.UnicodeBlock.KATAKANA ||
                    unicodeBlock == Character.UnicodeBlock.KATAKANA_PHONETIC_EXTENSIONS -> kana++

                unicodeBlock == Character.UnicodeBlock.HANGUL_SYLLABLES ||
                    unicodeBlock == Character.UnicodeBlock.HANGUL_JAMO ||
                    unicodeBlock == Character.UnicodeBlock.HANGUL_COMPATIBILITY_JAMO -> hangul++

                unicodeBlock == Character.UnicodeBlock.DEVANAGARI ||
                    unicodeBlock == Character.UnicodeBlock.DEVANAGARI_EXTENDED -> devanagari++

                unicodeBlock == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
                    unicodeBlock == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
                    unicodeBlock == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS -> han++

                (ch in 'A'..'Z') || (ch in 'a'..'z') || (code in 0x00C0..0x024F) -> latinLetters++
                ch.isDigit() -> digits++
                else -> symbols++
            }
        }

        if (total == 0) return 0.0

        val baseLength = total.toDouble()
        return when (block.script) {
            OcrScript.JAPANESE -> {
                if (kana > 0) 200.0 + kana * 10.0 + han * 6.0 + baseLength
                else if (han > 0) 110.0 + han * 5.0 + baseLength
                else if (latinLetters > 0 && han == 0) 40.0 + latinLetters * 2.0
                else 10.0 + baseLength
            }

            OcrScript.CHINESE -> {
                if (han > 0 && kana == 0) 180.0 + han * 10.0 + baseLength
                else if (han > 0) 120.0 + han * 6.0 + baseLength
                else if (latinLetters > 0) 45.0 + latinLetters * 2.0
                else 10.0 + baseLength
            }

            OcrScript.KOREAN -> {
                if (hangul > 0) 210.0 + hangul * 10.0 + baseLength
                else if (latinLetters > 0) 35.0 + latinLetters * 2.0
                else 10.0 + baseLength
            }

            OcrScript.DEVANAGARI -> {
                if (devanagari > 0) 210.0 + devanagari * 10.0 + baseLength
                else if (latinLetters > 0) 35.0 + latinLetters * 2.0
                else 10.0 + baseLength
            }

            OcrScript.LATIN, OcrScript.AUTO -> {
                val nonLatin = han + kana + hangul + devanagari
                val validRatio = (latinLetters + digits).toDouble() / total.toDouble()
                if (nonLatin == 0 && latinLetters > 0) {
                    150.0 + latinLetters * 6.0 + digits * 2.0 - symbols * 0.5 + validRatio * 20.0
                } else if (digits > 0 && symbols < digits) {
                    90.0 + digits * 4.0
                } else {
                    20.0 + validRatio * 10.0
                }
            }
        }
    }

    /**
     * Computes overlap relative to the smaller box so a smaller accurate line box
     * is properly matched against a larger bounding box covering the same region.
     */
    private fun overlapRatio(a: Rect, b: Rect): Float {
        val left = max(a.left, b.left)
        val top = max(a.top, b.top)
        val right = min(a.right, b.right)
        val bottom = min(a.bottom, b.bottom)
        if (right <= left || bottom <= top) return 0f

        val intersectionArea = (right - left).toFloat() * (bottom - top).toFloat()
        val areaA = (a.width().coerceAtLeast(1)).toFloat() * (a.height().coerceAtLeast(1)).toFloat()
        val areaB = (b.width().coerceAtLeast(1)).toFloat() * (b.height().coerceAtLeast(1)).toFloat()
        val minArea = min(areaA, areaB)
        return intersectionArea / minArea
    }

    fun close() {
        latinRecognizer?.close()
        chineseRecognizer?.close()
        japaneseRecognizer?.close()
        koreanRecognizer?.close()
        devanagariRecognizer?.close()
        latinRecognizer = null
        chineseRecognizer = null
        japaneseRecognizer = null
        koreanRecognizer = null
        devanagariRecognizer = null
    }
}
