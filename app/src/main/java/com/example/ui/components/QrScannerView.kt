package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.core.utils.ParsedQrResult
import com.example.core.utils.QrCodeAnalyzer
import com.example.core.utils.QrCodeHelper
import com.example.ui.theme.*
import java.util.concurrent.Executors

@Composable
fun QrScannerView(
    onQrDetected: (ParsedQrResult) -> Unit,
    onManualInputClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
    }

    var isTorchOn by remember { mutableStateOf(false) }
    var cameraInstance by remember { mutableStateOf<Camera?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isAnalyzingImage by remember { mutableStateOf(false) }
    var detectedData by remember { mutableStateOf<ParsedQrResult?>(null) }

    // Image Picker from Gallery / Screenshots
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            isAnalyzingImage = true
            errorMessage = null
            QrCodeHelper.decodeQrFromImageUri(
                context = context,
                uri = uri,
                onSuccess = { raw ->
                    isAnalyzingImage = false
                    val parsed = QrCodeHelper.parseQrString(raw)
                    detectedData = parsed
                    onQrDetected(parsed)
                },
                onError = { err ->
                    isAnalyzingImage = false
                    errorMessage = err
                }
            )
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "scan_laser")
    val laserFraction by infiniteTransition.animateFloat(
        initialValue = 0.05f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laser_anim"
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, DarkOutline, RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCodeScanner,
                        contentDescription = null,
                        tint = CyanPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "LIVE QR CODE SCANNER",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = CyanPrimary,
                            letterSpacing = 1.sp
                        )
                    )
                }

                if (hasCameraPermission) {
                    IconButton(
                        onClick = {
                            val next = !isTorchOn
                            isTorchOn = next
                            cameraInstance?.cameraControl?.enableTorch(next)
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (isTorchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                            contentDescription = "Flashlight",
                            tint = if (isTorchOn) AmberWarning else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Scanner Viewport Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
                    .border(1.dp, DarkOutline, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (hasCameraPermission) {
                    AndroidView(
                        factory = { ctx ->
                            val previewView = PreviewView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                            }

                            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                            cameraProviderFuture.addListener({
                                val cameraProvider = cameraProviderFuture.get()
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }

                                val analyzerExecutor = Executors.newSingleThreadExecutor()
                                val analyzer = QrCodeAnalyzer { rawText ->
                                    val parsed = QrCodeHelper.parseQrString(rawText)
                                    detectedData = parsed
                                    onQrDetected(parsed)
                                }

                                val imageAnalysis = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                    .also {
                                        it.setAnalyzer(analyzerExecutor, analyzer)
                                    }

                                val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                                try {
                                    cameraProvider.unbindAll()
                                    val cam = cameraProvider.bindToLifecycle(
                                        lifecycleOwner,
                                        cameraSelector,
                                        preview,
                                        imageAnalysis
                                    )
                                    cameraInstance = cam
                                } catch (e: Exception) {
                                    errorMessage = "Camera error: ${e.localizedMessage}"
                                }
                            }, ContextCompat.getMainExecutor(ctx))

                            previewView
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Scanner Overlay Reticle & Moving Laser
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val canvasWidth = size.width
                        val canvasHeight = size.height
                        val frameSize = minOf(canvasWidth * 0.72f, canvasHeight * 0.72f)
                        val left = (canvasWidth - frameSize) / 2f
                        val top = (canvasHeight - frameSize) / 2f
                        val right = left + frameSize
                        val bottom = top + frameSize

                        // Dim outer area
                        drawRect(
                            color = Color.Black.copy(alpha = 0.5f),
                            size = size
                        )

                        // Clear the center reticle
                        drawRoundRect(
                            color = Color.Transparent,
                            topLeft = Offset(left, top),
                            size = Size(frameSize, frameSize),
                            cornerRadius = CornerRadius(16f, 16f),
                            blendMode = BlendMode.Clear
                        )

                        // Reticle Border
                        drawRoundRect(
                            color = CyanPrimary.copy(alpha = 0.6f),
                            topLeft = Offset(left, top),
                            size = Size(frameSize, frameSize),
                            cornerRadius = CornerRadius(16f, 16f),
                            style = Stroke(width = 2.dp.toPx())
                        )

                        // Corner highlights
                        val cornerLen = 24.dp.toPx()
                        val strokeW = 4.dp.toPx()

                        // Top-left
                        drawLine(CyanPrimary, Offset(left, top), Offset(left + cornerLen, top), strokeWidth = strokeW)
                        drawLine(CyanPrimary, Offset(left, top), Offset(left, top + cornerLen), strokeWidth = strokeW)
                        // Top-right
                        drawLine(CyanPrimary, Offset(right, top), Offset(right - cornerLen, top), strokeWidth = strokeW)
                        drawLine(CyanPrimary, Offset(right, top), Offset(right, top + cornerLen), strokeWidth = strokeW)
                        // Bottom-left
                        drawLine(CyanPrimary, Offset(left, bottom), Offset(left + cornerLen, bottom), strokeWidth = strokeW)
                        drawLine(CyanPrimary, Offset(left, bottom), Offset(left, bottom - cornerLen), strokeWidth = strokeW)
                        // Bottom-right
                        drawLine(CyanPrimary, Offset(right, bottom), Offset(right - cornerLen, bottom), strokeWidth = strokeW)
                        drawLine(CyanPrimary, Offset(right, bottom), Offset(right, bottom - cornerLen), strokeWidth = strokeW)

                        // Scanning Laser line
                        val laserY = top + (frameSize * laserFraction)
                        drawLine(
                            color = CyanPrimary,
                            start = Offset(left + 8.dp.toPx(), laserY),
                            end = Offset(right - 8.dp.toPx(), laserY),
                            strokeWidth = 2.5.dp.toPx()
                        )
                    }

                    // Prompt inside scanner
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp)
                            .background(DarkSurface.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Point camera at MyOS QR code",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else {
                    // Camera Permission Request View
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = CyanPrimary,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Camera Access Required",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Grant camera permission to instantly scan PC pairing QR codes from your screen.",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("request_camera_permission_button")
                        ) {
                            Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Enable Camera", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (isAnalyzingImage) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.7f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(color = CyanPrimary, strokeWidth = 3.dp)
                            Text("Decoding QR from image...", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Quick Gallery / Screenshot Picker & Sample Test Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { imagePickerLauncher.launch("image/*") },
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DarkOutline),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("scan_from_gallery_button")
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = CyanPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pick Image / Screenshot", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }

                OutlinedButton(
                    onClick = {
                        // Quick test with sample QR data
                        val sample = "myos://HOME-PC:8443?token=4287e90a-3e8c-49dc-9228-faf7784633d7"
                        val parsed = QrCodeHelper.parseQrString(sample)
                        detectedData = parsed
                        onQrDetected(parsed)
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DarkOutline),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("quick_test_qr_button")
                ) {
                    Icon(Icons.Default.FlashAuto, contentDescription = null, tint = CyanPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Load Sample Token", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }

            // Detected Data Preview Card
            detectedData?.let { data ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CyanPrimary.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldAccent, modifier = Modifier.size(16.dp))
                            Text("QR Code Scanned Successfully", fontWeight = FontWeight.Bold, color = EmeraldAccent, fontSize = 12.sp)
                        }

                        Text(
                            text = "Target: ${data.protocol}://${data.host}:${data.port}",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 12.sp
                        )

                        if (data.token.isNotBlank()) {
                            Text(
                                text = "Token: ${data.token.take(12)}...${data.token.takeLast(6)}",
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // Error Banner
            errorMessage?.let { err ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = RedCritical.copy(alpha = 0.15f)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, RedCritical.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = RedCritical, modifier = Modifier.size(16.dp))
                        Text(err, color = RedCritical, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
