package com.textsnap.ocr.data

import android.graphics.Bitmap
import android.graphics.Rect

enum class OcrScript(val label: String) {
    AUTO("All Scripts"),
    LATIN("English/Latin"),
    CHINESE("Chinese"),
    JAPANESE("Japanese"),
    KOREAN("Korean"),
    DEVANAGARI("Hindi/Devanagari")
}

data class DetectedBlock(
    val id: Int,
    val text: String,
    val boundingBox: Rect?,
    val lines: List<String>,
    val script: OcrScript = OcrScript.LATIN
)

data class ScanResult(
    val fullText: String,
    val blocks: List<DetectedBlock>,
    val bitmap: Bitmap,
    val imageWidth: Int,
    val imageHeight: Int,
    val usedScript: OcrScript = OcrScript.AUTO
)

data class ScanHistoryItem(
    val id: String,
    val text: String,
    val timestamp: Long,
    val blockCount: Int
)
