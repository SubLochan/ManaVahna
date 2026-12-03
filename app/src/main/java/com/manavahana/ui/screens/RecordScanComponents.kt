package com.manavahana.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.manavahana.ui.LocalAppLanguage
import java.io.File

sealed interface RecordScanUiState {
    data object Idle : RecordScanUiState
    data object Scanning : RecordScanUiState
    data class Success(val summary: String, val scannedUri: Uri? = null) : RecordScanUiState
    data object NoTextFound : RecordScanUiState
    data class Error(val message: String) : RecordScanUiState
}

fun createTempScanImageUri(context: Context): Uri {
    val cacheDir = File(context.cacheDir, "ocr_scans").apply { mkdirs() }
    val imageFile = File(cacheDir, "scan_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.provider", imageFile)
}

@Composable
fun ScanImageActionCard(
    title: String,
    subtitle: String,
    scanState: RecordScanUiState,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onImageUriReady: (Uri) -> Unit,
    onClearStatus: () -> Unit,
    modifier: Modifier = Modifier,
    extraSuccessActionLabel: String? = null,
    onExtraSuccessAction: ((Uri) -> Unit)? = null
) {
    val context = LocalContext.current
    val langCode = LocalAppLanguage.current

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var permissionDeniedNote by remember { mutableStateOf(false) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            permissionDeniedNote = false
            onImageUriReady(uri)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedNote = false
            val tempUri = createTempScanImageUri(context)
            pendingCameraUri = tempUri
            takePictureLauncher.launch(tempUri)
        } else {
            permissionDeniedNote = true
        }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            permissionDeniedNote = false
            onImageUriReady(uri)
        }
    }

    fun launchCameraScan() {
        val hasCameraPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasCameraPerm) {
            val tempUri = createTempScanImageUri(context)
            pendingCameraUri = tempUri
            takePictureLauncher.launch(tempUri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val isScanning = scanState is RecordScanUiState.Scanning

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("scan_image_action_card"),
        shape = RoundedCornerShape(16.dp),
        color = accentColor.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DocumentScanner,
                        contentDescription = title,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 14.sp
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { launchCameraScan() },
                    enabled = !isScanning,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("scan_image_camera_btn"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = accentColor.copy(alpha = 0.18f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = "Camera Scan",
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when (langCode) {
                            "te" -> "కెమెరా"
                            "hi" -> "कैमरा"
                            else -> "Camera"
                        },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = {
                        galleryPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !isScanning,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("scan_image_gallery_btn"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = "Gallery Photo",
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when (langCode) {
                            "te" -> "గ్యాలరీ"
                            "hi" -> "गैलरी"
                            else -> "Gallery"
                        },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }

            AnimatedVisibility(visible = permissionDeniedNote) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                ) {
                    Text(
                        text = when (langCode) {
                            "te" -> "కెమెరా అనుమతి నిరాకరించబడింది. మీరు ఎప్పుడైనా గ్యాలరీ ద్వారా ఫోటో ఎంచుకోవచ్చు."
                            "hi" -> "कैमरा अनुमति नहीं मिली। आप गैलरी से फ़ोटो चुन सकते हैं।"
                            else -> "Camera permission declined. You can still pick any photo from Gallery."
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            AnimatedVisibility(visible = isScanning) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp)),
                        color = accentColor
                    )
                    Text(
                        text = when (langCode) {
                            "te" -> "ఆఫ్‌లైన్ ML Kit ద్వారా చిత్రాన్ని స్కాన్ చేస్తోంది..."
                            "hi" -> "ऑफ़लाइन ML Kit से इमेज स्कैन हो रही है..."
                            else -> "Reading image offline with ML Kit..."
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = accentColor
                    )
                }
            }

            AnimatedVisibility(visible = scanState is RecordScanUiState.Success) {
                val successState = scanState as? RecordScanUiState.Success
                if (successState != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scan_status_banner"),
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF065F46).copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Scan Success",
                                    tint = Color(0xFF10B981),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = successState.summary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = onClearStatus,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .testTag("scan_clear_status_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Dismiss scan status",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            if (extraSuccessActionLabel != null &&
                                onExtraSuccessAction != null &&
                                successState.scannedUri != null
                            ) {
                                TextButton(
                                    onClick = { onExtraSuccessAction(successState.scannedUri) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text(
                                        text = extraSuccessActionLabel,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = accentColor
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = scanState is RecordScanUiState.NoTextFound || scanState is RecordScanUiState.Error) {
                val warnText = when (scanState) {
                    is RecordScanUiState.Error -> scanState.message
                    is RecordScanUiState.NoTextFound -> when (langCode) {
                        "te" -> "స్పష్టమైన టెక్స్ట్ లేదా అంకెలు కనుగొనబడలేదు. మంచి వెలుతురులో మళ్ళీ ప్రయత్నించండి."
                        "hi" -> "कोई स्पष्ट टेक्स्ट नहीं मिला। बेहतर रोशनी में पुनः प्रयास करें या मैन्युअल दर्ज करें।"
                        else -> "No readable values found. Try better lighting or enter details manually."
                    }
                    else -> ""
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scan_status_banner"),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Scan Warning",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = warnText,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onClearStatus,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss warning",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
