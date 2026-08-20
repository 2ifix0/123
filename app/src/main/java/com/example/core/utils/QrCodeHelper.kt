package com.example.core.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.json.JSONObject

data class ParsedQrResult(
    val host: String,
    val port: String = "8443",
    val protocol: String = "https",
    val token: String = "",
    val name: String = "",
    val allowSelfSigned: Boolean = true,
    val rawText: String = ""
)

object QrCodeHelper {

    fun parseQrString(raw: String): ParsedQrResult {
        val trimmed = raw.trim()
        var host = ""
        var port = "8443"
        var protocol = "https"
        var token = ""
        var name = ""
        var allowSelfSigned = true

        try {
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                val json = JSONObject(trimmed)
                if (json.has("server")) {
                    val server = json.getString("server")
                    val parsed = parseUrl(server)
                    protocol = parsed.first
                    host = parsed.second
                    port = parsed.third
                } else {
                    if (json.has("host")) host = json.getString("host")
                    if (json.has("port")) port = json.get("port").toString()
                    if (json.has("protocol")) protocol = json.getString("protocol")
                }
                if (json.has("token")) token = json.getString("token")
                if (json.has("name")) name = json.getString("name")
                if (json.has("allowSelfSigned")) allowSelfSigned = json.getBoolean("allowSelfSigned")
            } else if (trimmed.startsWith("myos://") || trimmed.startsWith("myos-agent://") || trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                val normalizedUri = if (trimmed.startsWith("myos://") || trimmed.startsWith("myos-agent://")) {
                    // e.g. myos://HOME-PC:8443?token=4287e90a-3e8c-49dc-9228-faf7784633d7
                    val withoutScheme = trimmed.substringAfter("://")
                    val uri = Uri.parse("https://$withoutScheme")
                    uri
                } else {
                    Uri.parse(trimmed)
                }

                if (trimmed.startsWith("http://")) {
                    protocol = "http"
                } else {
                    protocol = "https"
                }

                host = normalizedUri.host ?: ""
                if (normalizedUri.port != -1) {
                    port = normalizedUri.port.toString()
                }

                normalizedUri.getQueryParameter("token")?.let { token = it }
                normalizedUri.getQueryParameter("name")?.let { name = it }
                normalizedUri.getQueryParameter("proto")?.let { protocol = it }
                normalizedUri.getQueryParameter("protocol")?.let { protocol = it }
                normalizedUri.getQueryParameter("selfSigned")?.let {
                    allowSelfSigned = it.toBooleanStrictOrNull() ?: true
                }

                if (name.isBlank() && host.isNotBlank()) {
                    name = host
                }
            } else if (trimmed.contains("?token=") || trimmed.contains("&token=")) {
                val uri = Uri.parse(if (!trimmed.contains("://")) "https://$trimmed" else trimmed)
                host = uri.host ?: ""
                if (uri.port != -1) port = uri.port.toString()
                uri.getQueryParameter("token")?.let { token = it }
                uri.getQueryParameter("name")?.let { name = it }
            } else if (trimmed.contains(":")) {
                // host:port:token format
                val parts = trimmed.split(":")
                host = parts[0].trim()
                if (parts.size > 1) {
                    val p = parts[1].trim().filter { it.isDigit() }
                    if (p.isNotEmpty()) port = p
                }
                if (parts.size > 2) {
                    token = parts[2].trim()
                }
            } else {
                token = trimmed
            }
        } catch (_: Exception) {
            // fallback
            token = trimmed
        }

        return ParsedQrResult(
            host = host,
            port = port,
            protocol = protocol,
            token = token,
            name = name,
            allowSelfSigned = allowSelfSigned,
            rawText = trimmed
        )
    }

    private fun parseUrl(serverUrl: String): Triple<String, String, String> {
        val proto = if (serverUrl.startsWith("http://")) "http" else "https"
        val clean = if (!serverUrl.startsWith("http://") && !serverUrl.startsWith("https://")) "https://$serverUrl" else serverUrl
        val uri = Uri.parse(clean)
        val host = uri.host ?: ""
        val port = if (uri.port != -1) uri.port.toString() else "8443"
        return Triple(proto, host, port)
    }

    /**
     * Decode QR from a picked image Uri using ML Kit with ZXing fallback
     */
    fun decodeQrFromImageUri(
        context: Context,
        uri: Uri,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = true
                }
            } else {
                @Suppress("DEPRECATION")
                MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
            }

            if (bitmap == null) {
                onError("Unable to load image file.")
                return
            }

            // 1. Try ML Kit Barcode
            val image = InputImage.fromBitmap(bitmap, 0)
            val options = BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE, Barcode.FORMAT_ALL_FORMATS)
                .build()
            val scanner = BarcodeScanning.getClient(options)

            scanner.process(image)
                .addOnSuccessListener { barcodes ->
                    val qrCode = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }
                    if (qrCode != null && !qrCode.rawValue.isNullOrBlank()) {
                        onSuccess(qrCode.rawValue!!)
                    } else {
                        // 2. Try ZXing fallback for high-contrast bitmap decoding
                        val zxingResult = decodeWithZxing(bitmap)
                        if (zxingResult != null) {
                            onSuccess(zxingResult)
                        } else {
                            onError("No valid QR code found in the selected image.")
                        }
                    }
                }
                .addOnFailureListener {
                    val zxingResult = decodeWithZxing(bitmap)
                    if (zxingResult != null) {
                        onSuccess(zxingResult)
                    } else {
                        onError("Failed to scan QR: ${it.localizedMessage}")
                    }
                }
        } catch (e: Exception) {
            onError("Image read error: ${e.localizedMessage}")
        }
    }

    private fun decodeWithZxing(bitmap: Bitmap): String? {
        return try {
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val source = RGBLuminanceSource(width, height, pixels)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            val reader = MultiFormatReader()
            val result = reader.decode(binaryBitmap)
            result?.text
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * CameraX ImageAnalyzer for high FPS continuous QR code recognition
 */
class QrCodeAnalyzer(
    private val onQrCodeDetected: (String) -> Unit
) : ImageAnalysis.Analyzer {

    private val options = BarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
        .build()
    private val scanner = BarcodeScanning.getClient(options)
    private var isScanningEnabled = true

    fun setScanningEnabled(enabled: Boolean) {
        isScanningEnabled = enabled
    }

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        if (!isScanningEnabled) {
            imageProxy.close()
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage != null) {
            val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
            scanner.process(image)
                .addOnSuccessListener { barcodes ->
                    val qrCode = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }
                    if (qrCode != null && !qrCode.rawValue.isNullOrBlank()) {
                        onQrCodeDetected(qrCode.rawValue!!)
                    }
                }
                .addOnCompleteListener {
                    imageProxy.close()
                }
        } else {
            imageProxy.close()
        }
    }
}
