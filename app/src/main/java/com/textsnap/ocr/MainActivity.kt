package com.textsnap.ocr

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import java.io.File
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.textsnap.ocr.data.OcrScript
import com.textsnap.ocr.data.ScanHistoryItem
import com.textsnap.ocr.data.ScanHistoryStore
import com.textsnap.ocr.data.ScanResult
import com.textsnap.ocr.ocr.ImageUtils
import com.textsnap.ocr.ocr.OcrEngine
import com.textsnap.ocr.ui.screens.HistoryScreen
import com.textsnap.ocr.ui.screens.ScanScreen
import com.textsnap.ocr.ui.theme.TextSnapTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AppTab {
    SCAN,
    HISTORY
}

class MainActivity : ComponentActivity() {

    private var sharedImageUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            TextSnapTheme {
                TextSnapApp(
                    initialSharedUri = sharedImageUri,
                    onSharedUriConsumed = { sharedImageUri = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (uri != null) {
                sharedImageUri = uri
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TextSnapApp(
    initialSharedUri: Uri?,
    onSharedUriConsumed: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val ocrEngine = remember { OcrEngine() }
    val historyStore = remember { ScanHistoryStore(context) }

    DisposableEffect(Unit) {
        onDispose { ocrEngine.close() }
    }

    var activeTab by remember { mutableStateOf(AppTab.SCAN) }
    var scanResult by remember { mutableStateOf<ScanResult?>(null) }
    var editedText by remember { mutableStateOf("") }
    var isScanning by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var justCopied by remember { mutableStateOf(false) }
    var selectedScript by remember { mutableStateOf(OcrScript.AUTO) }
    var historyItems by remember { mutableStateOf<List<ScanHistoryItem>>(historyStore.loadAll()) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    fun showFeedback(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    fun copyToClipboard(text: String, message: String) {
        if (text.isBlank()) return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Scanned Text", text))
        justCopied = true
        showFeedback(message)
        scope.launch {
            delay(1800)
            justCopied = false
        }
    }

    fun shareText(text: String) {
        if (text.isBlank()) return
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, text)
            type = "text/plain"
        }
        val chooser = Intent.createChooser(sendIntent, "Share scanned text")
        context.startActivity(chooser)
    }

    fun processBitmap(bitmap: Bitmap, script: OcrScript = selectedScript) {
        scope.launch {
            isScanning = true
            errorMessage = null
            activeTab = AppTab.SCAN
            try {
                val result = ocrEngine.recognizeText(bitmap, script)
                scanResult = result
                editedText = result.fullText
                if (result.fullText.isNotBlank()) {
                    historyItems = historyStore.save(result.fullText, result.blocks.size)
                }
            } catch (e: Exception) {
                errorMessage = "Could not scan this photo. ${e.localizedMessage ?: "Please try again."}"
            } finally {
                isScanning = false
            }
        }
    }

    fun processImageUri(uri: Uri) {
        scope.launch {
            isScanning = true
            errorMessage = null
            activeTab = AppTab.SCAN
            val loadResult = withContext(Dispatchers.IO) {
                ImageUtils.loadBitmapFromUri(context, uri)
            }
            val bitmap = loadResult.bitmap
            if (bitmap == null) {
                isScanning = false
                errorMessage = loadResult.errorDetail ?: "Could not open the selected image."
                return@launch
            }
            processBitmap(bitmap)
        }
    }

    fun processCameraFile(file: File, fallbackUri: Uri?) {
        scope.launch {
            isScanning = true
            errorMessage = null
            activeTab = AppTab.SCAN
            val loadResult = withContext(Dispatchers.IO) {
                val fromFile = ImageUtils.loadBitmapFromFile(file)
                if (fromFile.bitmap != null || fallbackUri == null) {
                    fromFile
                } else {
                    ImageUtils.loadBitmapFromUri(context, fallbackUri)
                }
            }
            val bitmap = loadResult.bitmap
            if (bitmap == null) {
                isScanning = false
                errorMessage = loadResult.errorDetail ?: "Could not open the captured photo."
                return@launch
            }
            processBitmap(bitmap)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            processImageUri(uri)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        val uri = pendingCameraUri
        pendingCameraFile = null
        pendingCameraUri = null
        if (success) {
            if (file != null) {
                processCameraFile(file, uri)
            } else if (uri != null) {
                processImageUri(uri)
            }
        }
    }

    fun launchCamera() {
        val file = ImageUtils.createTempImageFile(context)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        pendingCameraFile = file
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCamera()
        } else {
            showFeedback("Camera permission is needed to take a photo")
        }
    }

    fun requestCameraAndCapture() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            launchCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(initialSharedUri) {
        if (initialSharedUri != null) {
            processImageUri(initialSharedUri)
            onSharedUriConsumed()
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = if (activeTab == AppTab.SCAN) "Text Detector" else "History",
                        fontWeight = FontWeight.SemiBold
                    )
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                NavigationBarItem(
                    selected = activeTab == AppTab.SCAN,
                    onClick = { activeTab = AppTab.SCAN },
                    icon = { Icon(Icons.Outlined.DocumentScanner, contentDescription = null) },
                    label = { Text("Scan") }
                )
                NavigationBarItem(
                    selected = activeTab == AppTab.HISTORY,
                    onClick = { activeTab = AppTab.HISTORY },
                    icon = { Icon(Icons.Outlined.History, contentDescription = null) },
                    label = { Text("History") }
                )
            }
        }
    ) { innerPadding ->
        when (activeTab) {
            AppTab.SCAN -> ScanScreen(
                scanResult = scanResult,
                editedText = editedText,
                isScanning = isScanning,
                errorMessage = errorMessage,
                justCopied = justCopied,
                selectedScript = selectedScript,
                onScriptSelected = { script ->
                    selectedScript = script
                    val current = scanResult
                    if (current != null) {
                        processBitmap(current.bitmap, script)
                    }
                },
                onEditedTextChange = { editedText = it },
                onTakePhoto = ::requestCameraAndCapture,
                onPickPhoto = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onRotateAndRescan = {
                    val current = scanResult ?: return@ScanScreen
                    scope.launch {
                        isScanning = true
                        val rotated = withContext(Dispatchers.Default) {
                            ImageUtils.rotateBitmap(
                                current.bitmap.copy(Bitmap.Config.ARGB_8888, false),
                                90f
                            )
                        }
                        processBitmap(rotated)
                    }
                },
                onCopyText = ::copyToClipboard,
                onShareText = ::shareText,
                onClearScan = {
                    scanResult = null
                    editedText = ""
                    errorMessage = null
                },
                modifier = Modifier.padding(innerPadding)
            )

            AppTab.HISTORY -> HistoryScreen(
                items = historyItems,
                onCopyItem = { copyToClipboard(it, "Copied from history") },
                onShareItem = ::shareText,
                onDeleteItem = { id ->
                    historyItems = historyStore.delete(id)
                },
                onClearAll = {
                    historyStore.clearAll()
                    historyItems = emptyList()
                    showFeedback("History cleared")
                },
                modifier = Modifier.padding(innerPadding)
            )
        }
    }
}
