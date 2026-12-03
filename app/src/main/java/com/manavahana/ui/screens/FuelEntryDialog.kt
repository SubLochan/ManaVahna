package com.manavahana.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.manavahana.data.model.FuelLog
import com.manavahana.data.model.Vehicle
import com.manavahana.ocr.ImageTextExtractor
import com.manavahana.ocr.RecordImageParsers
import com.manavahana.ui.LocalAppLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FuelEntryCalculations {
    const val DEFAULT_PRICE_PER_LITER = 102.50

    fun formatDecimal(value: Double): String {
        return if (value == value.toLong().toDouble()) {
            value.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", value)
        }
    }

    fun calculateLitersFromAmount(amountText: String, pricePerLiterText: String, fallbackPrice: Double): String? {
        val amt = amountText.toDoubleOrNull() ?: return null
        val price = pricePerLiterText.toDoubleOrNull()?.takeIf { it > 0 } ?: fallbackPrice
        if (price <= 0) return null
        return String.format(Locale.US, "%.2f", amt / price)
    }

    fun calculateAmountFromLiters(litersText: String, pricePerLiterText: String, fallbackPrice: Double): String? {
        val liters = litersText.toDoubleOrNull() ?: return null
        val price = pricePerLiterText.toDoubleOrNull()?.takeIf { it > 0 } ?: fallbackPrice
        if (price <= 0) return null
        return String.format(Locale.US, "%.2f", liters * price)
    }

    fun resolveFuelLogOnSave(
        existingId: Int,
        vehicleId: Int,
        fuelDate: Long,
        totalAmountText: String,
        litersText: String,
        pricePerLiterText: String,
        odometerText: String,
        stationName: String,
        fallbackPrice: Double,
        previousOdometer: Double?
    ): FuelLog? {
        val total = totalAmountText.toDoubleOrNull() ?: return null
        if (total <= 0.0 || vehicleId <= 0) return null
        val safeFallbackPrice = if (fallbackPrice > 0) fallbackPrice else DEFAULT_PRICE_PER_LITER
        val parsedLiters = litersText.toDoubleOrNull()
        val parsedPrice = pricePerLiterText.toDoubleOrNull()?.takeIf { it > 0 }

        val liters = parsedLiters ?: (total / (parsedPrice ?: safeFallbackPrice))
        val price = parsedPrice ?: (if (liters > 0) total / liters else safeFallbackPrice)
        val odometer = odometerText.toDoubleOrNull() ?: (previousOdometer ?: 0.0)

        return FuelLog(
            id = existingId,
            vehicleId = vehicleId,
            fuelDate = fuelDate,
            litersFilled = liters,
            pricePerLiter = price,
            totalAmount = total,
            odometerReading = odometer,
            fuelStationName = stationName.trim().ifBlank { "Local Pump" }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FuelEntryDialog(
    vehicles: List<Vehicle>,
    allFuelLogs: List<FuelLog>,
    initialVehicleId: Int,
    allowVehicleSelection: Boolean,
    editingFuel: FuelLog? = null,
    onDismiss: () -> Unit,
    onSave: (FuelLog) -> Unit
) {
    val context = LocalContext.current
    val langCode = LocalAppLanguage.current
    val sdf = remember { SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()) }

    val presetAmounts = remember { listOf(200.0, 500.0, 1000.0, 1500.0, 2000.0) }
    val popularStations = remember { listOf("Indian Oil", "HP", "Bharat Petroleum", "Shell", "Jio-bp", "Nayara") }

    var selectedVehicleId by remember(editingFuel, initialVehicleId) {
        mutableStateOf(editingFuel?.vehicleId ?: initialVehicleId.takeIf { it > 0 } ?: vehicles.firstOrNull()?.id ?: 0)
    }

    val latestVehicleLog = remember(selectedVehicleId, allFuelLogs, editingFuel) {
        allFuelLogs
            .filter { it.vehicleId == selectedVehicleId && (editingFuel == null || it.id != editingFuel.id) }
            .maxByOrNull { it.fuelDate }
    }
    val previousOdometer = latestVehicleLog?.odometerReading
    val fallbackPrice = latestVehicleLog?.pricePerLiter?.takeIf { it > 0 } ?: FuelEntryCalculations.DEFAULT_PRICE_PER_LITER

    var totalAmountInput by remember(editingFuel) {
        mutableStateOf(
            if (editingFuel != null && editingFuel.totalAmount > 0) {
                FuelEntryCalculations.formatDecimal(editingFuel.totalAmount)
            } else {
                ""
            }
        )
    }
    var litersFilledInput by remember(editingFuel) {
        mutableStateOf(
            if (editingFuel != null && editingFuel.litersFilled > 0) {
                String.format(Locale.US, "%.2f", editingFuel.litersFilled)
            } else {
                ""
            }
        )
    }
    var pricePerLiterInput by remember(editingFuel) {
        mutableStateOf(
            when {
                editingFuel != null && editingFuel.pricePerLiter > 0 ->
                    String.format(Locale.US, "%.2f", editingFuel.pricePerLiter)
                editingFuel != null && editingFuel.litersFilled > 0 ->
                    String.format(Locale.US, "%.2f", editingFuel.totalAmount / editingFuel.litersFilled)
                else -> String.format(Locale.US, "%.2f", fallbackPrice)
            }
        )
    }
    var odometerInput by remember(editingFuel) {
        mutableStateOf(
            if (editingFuel != null && editingFuel.odometerReading > 0) {
                FuelEntryCalculations.formatDecimal(editingFuel.odometerReading)
            } else {
                ""
            }
        )
    }
    var fuelStationName by remember(editingFuel) {
        mutableStateOf(editingFuel?.fuelStationName?.ifBlank { "Indian Oil" } ?: "Indian Oil")
    }
    var isCustomStation by remember(editingFuel) {
        mutableStateOf(
            editingFuel != null &&
                editingFuel.fuelStationName.isNotBlank() &&
                editingFuel.fuelStationName !in popularStations
        )
    }
    var fuelDate by remember(editingFuel) {
        mutableStateOf(editingFuel?.fuelDate ?: System.currentTimeMillis())
    }

    // Update default ₹/L when user switches vehicle while adding a new entry
    LaunchedEffect(selectedVehicleId) {
        if (editingFuel == null) {
            val vehLatest = allFuelLogs
                .filter { it.vehicleId == selectedVehicleId }
                .maxByOrNull { it.fuelDate }
            if (vehLatest != null && vehLatest.pricePerLiter > 0) {
                val newPriceStr = String.format(Locale.US, "%.2f", vehLatest.pricePerLiter)
                pricePerLiterInput = newPriceStr
                if (totalAmountInput.isNotBlank()) {
                    FuelEntryCalculations.calculateLitersFromAmount(
                        totalAmountInput,
                        newPriceStr,
                        vehLatest.pricePerLiter
                    )?.let { litersFilledInput = it }
                }
            }
        }
    }

    val amountFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (editingFuel == null) {
            delay(150)
            try {
                amountFocusRequester.requestFocus()
            } catch (_: Exception) {
            }
        }
    }

    val coroutineScope = rememberCoroutineScope()
    var scanState by remember { mutableStateOf<RecordScanUiState>(RecordScanUiState.Idle) }

    fun handleFuelImageScan(uri: android.net.Uri) {
        coroutineScope.launch {
            scanState = RecordScanUiState.Scanning
            try {
                val ocr = ImageTextExtractor.extractTextFromUri(context, uri)
                val parsed = RecordImageParsers.parseFuelReceiptOrMeter(ocr.orderedLines)
                val count = parsed.detectedFieldCount()
                if (count == 0) {
                    scanState = RecordScanUiState.NoTextFound
                } else {
                    parsed.pricePerLiter?.let {
                        pricePerLiterInput = String.format(Locale.US, "%.2f", it)
                    }
                    parsed.totalAmount?.let {
                        totalAmountInput = FuelEntryCalculations.formatDecimal(it)
                    }
                    parsed.litersFilled?.let {
                        litersFilledInput = String.format(Locale.US, "%.2f", it)
                    }
                    if (parsed.totalAmount != null && parsed.litersFilled == null) {
                        FuelEntryCalculations.calculateLitersFromAmount(
                            totalAmountInput,
                            pricePerLiterInput,
                            fallbackPrice
                        )?.let { litersFilledInput = it }
                    } else if (parsed.totalAmount == null && parsed.litersFilled != null) {
                        FuelEntryCalculations.calculateAmountFromLiters(
                            litersFilledInput,
                            pricePerLiterInput,
                            fallbackPrice
                        )?.let { totalAmountInput = it }
                    }
                    parsed.odometerReading?.let {
                        odometerInput = FuelEntryCalculations.formatDecimal(it)
                    }
                    parsed.fuelStationName?.let { station ->
                        val matchedChip = popularStations.firstOrNull { it.equals(station, ignoreCase = true) }
                        if (matchedChip != null) {
                            isCustomStation = false
                            fuelStationName = matchedChip
                        } else {
                            isCustomStation = true
                            fuelStationName = station
                        }
                    }
                    parsed.fuelDateMillis?.let {
                        fuelDate = it
                    }
                    val msg = when (langCode) {
                        "te" -> "$count ఫీల్డ్‌లు పూరించబడ్డాయి — సేవ్ చేసే ముందు సరిచూసుకోండి"
                        "hi" -> "$count फ़ील्ड भरे गए — सेव करने से पहले जांचें"
                        else -> "$count field(s) pre-filled from image — review before saving"
                    }
                    scanState = RecordScanUiState.Success(summary = msg, scannedUri = uri)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                scanState = RecordScanUiState.Error(e.localizedMessage ?: "Failed to scan image.")
            }
        }
    }

    val accentAmber = Color(0xFFFFA000)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 480.dp)
                .padding(10.dp)
                .testTag("fuel_entry_dialog_card"),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 16.dp),
            border = BorderStroke(1.5.dp, accentAmber.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header matching Shortcut Widget
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(accentAmber),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocalGasStation,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Column {
                            Text(
                                text = if (editingFuel != null) {
                                    when (langCode) {
                                        "te" -> "ఇంధన ఖర్చు సవరించండి"
                                        "hi" -> "ईंधन खर्च संपादित करें"
                                        else -> "Edit Fuel Expense"
                                    }
                                } else {
                                    when (langCode) {
                                        "te" -> "ఇంధన ఖర్చు నమోదు"
                                        "hi" -> "ईंधन खर्च दर्ज करें"
                                        else -> "Log Fuel Expense"
                                    }
                                },
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when (langCode) {
                                    "te" -> "త్వరిత ఇంధన నమోదు"
                                    "hi" -> "त्वरित ईंधन प्रविष्टि"
                                    else -> "Quick Fuel Entry"
                                },
                                fontSize = 11.5.sp,
                                color = accentAmber,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Vehicle Selector Card
                val currentVeh = vehicles.find { it.id == selectedVehicleId } ?: vehicles.firstOrNull()
                if (currentVeh != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = when (langCode) {
                                "te" -> "వాహనం"
                                "hi" -> "वाहन"
                                else -> "Vehicle"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        var expandedVehicleMenu by remember { mutableStateOf(false) }

                        OutlinedCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (allowVehicleSelection) {
                                        Modifier.clickable { expandedVehicleMenu = true }
                                    } else {
                                        Modifier
                                    }
                                )
                                .testTag("fuel_dialog_vehicle_card"),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.outlinedCardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = getVehicleIcon(currentVeh.vehicleType),
                                        contentDescription = currentVeh.vehicleType,
                                        tint = accentAmber,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column {
                                        Text(
                                            text = currentVeh.vehicleName,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        Text(
                                            text = "${currentVeh.vehicleNumber} • ${currentVeh.fuelType}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (allowVehicleSelection) {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = "Select vehicle")
                                }
                            }

                            if (allowVehicleSelection) {
                                DropdownMenu(
                                    expanded = expandedVehicleMenu,
                                    onDismissRequest = { expandedVehicleMenu = false }
                                ) {
                                    vehicles.forEach { v ->
                                        DropdownMenuItem(
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = getVehicleIcon(v.vehicleType),
                                                    contentDescription = v.vehicleType,
                                                    tint = accentAmber,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            },
                                            text = { Text("${v.vehicleName} (${v.vehicleNumber})") },
                                            onClick = {
                                                selectedVehicleId = v.id
                                                expandedVehicleMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Scan Fuel Pump Meter or Receipt (Offline OCR)
                ScanImageActionCard(
                    title = when (langCode) {
                        "te" -> "మీటర్ / రసీదు స్కాన్ చేయండి"
                        "hi" -> "मीटर / रसीद स्कैन करें"
                        else -> "Scan Pump Meter / Receipt"
                    },
                    subtitle = when (langCode) {
                        "te" -> "మొత్తం, లీటర్లు, ధర, ఓడోమీటర్ & తేదీని ఆఫ్‌లైన్‌లో పూరించండి"
                        "hi" -> "राशि, लीटर, दर, ओडोमीटर और तारीख ऑफ़लाइन भरें"
                        else -> "Auto-fill amount, liters, ₹/L, odometer & date offline"
                    },
                    scanState = scanState,
                    accentColor = accentAmber,
                    onImageUriReady = { handleFuelImageScan(it) },
                    onClearStatus = { scanState = RecordScanUiState.Idle }
                )

                // Fuel Amount (₹) + Quick Preset Chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = when (langCode) {
                            "te" -> "ఖర్చు మొత్తం (₹)"
                            "hi" -> "कुल राशि (₹)"
                            else -> "Fuel Amount (₹)"
                        },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    OutlinedTextField(
                        value = totalAmountInput,
                        onValueChange = { newVal ->
                            totalAmountInput = newVal
                            FuelEntryCalculations.calculateLitersFromAmount(
                                newVal,
                                pricePerLiterInput,
                                fallbackPrice
                            )?.let { litersFilledInput = it }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        leadingIcon = {
                            Text("₹", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = accentAmber)
                        },
                        trailingIcon = {
                            if (totalAmountInput.isNotBlank()) {
                                IconButton(onClick = { totalAmountInput = ""; litersFilledInput = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        placeholder = { Text("e.g. 500") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(amountFocusRequester)
                            .testTag("fuel_amount_input")
                    )

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        items(presetAmounts) { amt ->
                            val isSelected = totalAmountInput == amt.toInt().toString() || totalAmountInput == amt.toString()
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) accentAmber else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                contentColor = if (isSelected) Color.Black else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        val amountStr = amt.toInt().toString()
                                        totalAmountInput = amountStr
                                        FuelEntryCalculations.calculateLitersFromAmount(
                                            amountStr,
                                            pricePerLiterInput,
                                            fallbackPrice
                                        )?.let { litersFilledInput = it }
                                    }
                                    .testTag("fuel_preset_${amt.toInt()}")
                            ) {
                                Text(
                                    text = "₹${amt.toInt()}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Liters & ₹ / Liter Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = litersFilledInput,
                        onValueChange = { newVal ->
                            litersFilledInput = newVal
                            FuelEntryCalculations.calculateAmountFromLiters(
                                newVal,
                                pricePerLiterInput,
                                fallbackPrice
                            )?.let { totalAmountInput = it }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        label = {
                            Text(
                                when (langCode) {
                                    "te" -> "లీటర్లు"
                                    "hi" -> "लीटर"
                                    else -> "Liters"
                                }
                            )
                        },
                        placeholder = { Text("e.g. 4.88") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("fuel_liters_input")
                    )

                    OutlinedTextField(
                        value = pricePerLiterInput,
                        onValueChange = { newVal ->
                            pricePerLiterInput = newVal
                            if (totalAmountInput.isNotBlank()) {
                                FuelEntryCalculations.calculateLitersFromAmount(
                                    totalAmountInput,
                                    newVal,
                                    fallbackPrice
                                )?.let { litersFilledInput = it }
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        label = {
                            Text(
                                when (langCode) {
                                    "te" -> "ధర/లీ."
                                    "hi" -> "मूल्य/ली."
                                    else -> "₹ / Liter"
                                }
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("fuel_price_input")
                    )
                }

                // Odometer Reading + Previous logged helper
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value = odometerInput,
                        onValueChange = { odometerInput = it },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = {
                            Text(
                                when (langCode) {
                                    "te" -> "ప్రస్తుత ఓడోమీటర్ (కి.మీ.)"
                                    "hi" -> "वर्तमान ओडोमीटर (किमी)"
                                    else -> "Current Odometer (km)"
                                }
                            )
                        },
                        placeholder = {
                            Text(
                                if (previousOdometer != null && previousOdometer > 0) {
                                    "e.g. ${(previousOdometer + 100).toInt()}"
                                } else {
                                    "e.g. 15400"
                                }
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("fuel_odometer_input")
                    )

                    if (previousOdometer != null && previousOdometer > 0) {
                        Text(
                            text = when (langCode) {
                                "te" -> "గత రీడింగ్: ${String.format(Locale.US, "%.0f", previousOdometer)} కి.మీ."
                                "hi" -> "पिछली रीडिंग: ${String.format(Locale.US, "%.0f", previousOdometer)} किमी"
                                else -> "Previous logged: ${String.format(Locale.US, "%.0f", previousOdometer)} km"
                            },
                            fontSize = 11.sp,
                            color = accentAmber,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }

                // Fuel Station Quick Select Chips (+ Other for custom station)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = when (langCode) {
                            "te" -> "ఇంధన కేంద్రం"
                            "hi" -> "ईंधन स्टेशन"
                            else -> "Fuel Station"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(popularStations) { station ->
                            val isSelected = !isCustomStation && fuelStationName == station
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    isCustomStation = false
                                    fuelStationName = station
                                },
                                label = { Text(station, fontSize = 11.5.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accentAmber.copy(alpha = 0.2f),
                                    selectedLabelColor = accentAmber
                                )
                            )
                        }
                        item {
                            FilterChip(
                                selected = isCustomStation,
                                onClick = {
                                    isCustomStation = true
                                    if (fuelStationName in popularStations) {
                                        fuelStationName = ""
                                    }
                                },
                                label = {
                                    Text(
                                        when (langCode) {
                                            "te" -> "ఇతర"
                                            "hi" -> "अन्य"
                                            else -> "Other"
                                        },
                                        fontSize = 11.5.sp
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accentAmber.copy(alpha = 0.2f),
                                    selectedLabelColor = accentAmber
                                )
                            )
                        }
                    }

                    if (isCustomStation) {
                        OutlinedTextField(
                            value = fuelStationName,
                            onValueChange = { fuelStationName = it },
                            label = {
                                Text(
                                    when (langCode) {
                                        "te" -> "కేంద్రం పేరు"
                                        "hi" -> "स्टेशन का नाम"
                                        else -> "Custom Station Name"
                                    }
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .testTag("fuel_custom_station_input")
                        )
                    }
                }

                // Fuel Date Picker (defaults to today or editing log's date)
                DatePickerField(
                    label = when (langCode) {
                        "te" -> "తేదీ"
                        "hi" -> "तारीख"
                        else -> "Date"
                    },
                    timestamp = fuelDate,
                    onDateSelected = { fuelDate = it },
                    context = context,
                    sdf = sdf
                )

                // Action Buttons
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val canSave = selectedVehicleId > 0 &&
                        totalAmountInput.isNotBlank() &&
                        (totalAmountInput.toDoubleOrNull() ?: 0.0) > 0.0

                    Button(
                        onClick = {
                            val resolved = FuelEntryCalculations.resolveFuelLogOnSave(
                                existingId = editingFuel?.id ?: 0,
                                vehicleId = selectedVehicleId,
                                fuelDate = fuelDate,
                                totalAmountText = totalAmountInput,
                                litersText = litersFilledInput,
                                pricePerLiterText = pricePerLiterInput,
                                odometerText = odometerInput,
                                stationName = fuelStationName,
                                fallbackPrice = fallbackPrice,
                                previousOdometer = previousOdometer
                            )
                            if (resolved != null) {
                                onSave(resolved)
                            }
                        },
                        enabled = canSave,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("save_fuel_entry_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentAmber,
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (editingFuel != null) {
                                when (langCode) {
                                    "te" -> "ఇంధన ఖర్చు అప్‌డేట్ చేయండి"
                                    "hi" -> "ईंधन खर्च अपडेट करें"
                                    else -> "Update Fuel Expense"
                                }
                            } else {
                                when (langCode) {
                                    "te" -> "ఇంధన ఖర్చు సేవ్ చేయండి"
                                    "hi" -> "ईंधन खर्च सहेजें"
                                    else -> "Save Fuel Expense"
                                }
                            },
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }

                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("cancel_fuel_entry_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = when (langCode) {
                                "te" -> "రద్దు చేయి"
                                "hi" -> "रद्द करें"
                                else -> "Cancel"
                            },
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}
