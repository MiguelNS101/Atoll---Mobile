package com.example.ui.devices

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.theme.LocalAtollTokens
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun QrScannerDialog(
    onQrDetected: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val context = LocalContext.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .testTag("qr_scanner_dialog"),
            shape = tokens.cardShape,
            color = tokens.surface,
            border = BorderStroke(tokens.borderWidth, tokens.borderFocus),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCodeScanner,
                            contentDescription = null,
                            tint = tokens.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = tokens.formatLabel(stringResource(R.string.qr_scanner_title)),
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.textPrimary,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("qr_scanner_close_icon"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.qr_scanner_close),
                            tint = tokens.textMuted,
                        )
                    }
                }

                when {
                    !hasCameraPermission -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = tokens.buttonShape,
                            color = tokens.surfaceElevated,
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = tokens.formatLabel(stringResource(R.string.qr_scanner_permission_title)),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = tokens.textPrimary,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = stringResource(R.string.qr_scanner_permission_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textMuted,
                                    textAlign = TextAlign.Center,
                                )
                                Button(
                                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                    shape = tokens.buttonShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = tokens.primary,
                                        contentColor = tokens.onPrimary,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("qr_scanner_permission_button"),
                                ) {
                                    Text(text = tokens.formatLabel(stringResource(R.string.qr_scanner_request_permission)))
                                }
                            }
                        }
                    }

                    cameraError != null -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = tokens.buttonShape,
                            color = tokens.surfaceElevated,
                            border = BorderStroke(tokens.borderWidth, tokens.error),
                        ) {
                            Text(
                                text = cameraError ?: stringResource(R.string.qr_scanner_camera_error),
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.error,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }

                    else -> {
                        Text(
                            text = stringResource(R.string.qr_scanner_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textMuted,
                        )
                        CameraQrPreviewBox(
                            onPairingUriFound = onQrDetected,
                            onCameraError = { msg -> cameraError = msg },
                        )
                    }
                }

                OutlinedButton(
                    onClick = onDismiss,
                    shape = tokens.buttonShape,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("qr_scanner_dismiss_button"),
                ) {
                    Text(
                        text = tokens.formatLabel(stringResource(R.string.qr_scanner_close)),
                        color = tokens.textPrimary,
                    )
                }
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
private fun CameraQrPreviewBox(
    onPairingUriFound: (String) -> Unit,
    onCameraError: (String) -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val fallbackError = stringResource(R.string.qr_scanner_camera_error)

    val detectedOnce = remember { AtomicBoolean(false) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        BarcodeScanning.getClient(options)
    }

    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { cameraProviderRef?.unbindAll() }
            runCatching { scanner.close() }
            runCatching { analysisExecutor.shutdown() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(tokens.buttonShape)
            .background(tokens.bg),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }

                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener(
                    {
                        runCatching {
                            val provider = providerFuture.get()
                            cameraProviderRef = provider

                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }

                            val analysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()

                            analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                val mediaImage = imageProxy.image
                                if (mediaImage == null || detectedOnce.get()) {
                                    imageProxy.close()
                                    return@setAnalyzer
                                }

                                val inputImage = InputImage.fromMediaImage(
                                    mediaImage,
                                    imageProxy.imageInfo.rotationDegrees,
                                )
                                scanner.process(inputImage)
                                    .addOnSuccessListener { barcodes ->
                                        val pairingUri = barcodes.firstNotNullOfOrNull { barcode ->
                                            val raw = barcode.rawValue?.trim()
                                            if (raw != null && raw.startsWith("atoll://pair?", ignoreCase = true)) {
                                                raw
                                            } else {
                                                null
                                            }
                                        }
                                        if (pairingUri != null && detectedOnce.compareAndSet(false, true)) {
                                            ContextCompat.getMainExecutor(ctx).execute {
                                                onPairingUriFound(pairingUri)
                                            }
                                        }
                                    }
                                    .addOnCompleteListener {
                                        imageProxy.close()
                                    }
                            }

                            provider.unbindAll()
                            provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                analysis,
                            )
                        }.onFailure { err ->
                            onCameraError(err.message ?: fallbackError)
                        }
                    },
                    ContextCompat.getMainExecutor(ctx),
                )

                previewView
            },
        )

        // Minimal viewfinder frame overlay
        Surface(
            modifier = Modifier.size(200.dp),
            shape = tokens.cardShape,
            color = tokens.bg.copy(alpha = 0f),
            border = BorderStroke(2.dp, tokens.primary),
        ) {}
    }
}
