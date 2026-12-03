package com.manavahana.ocr

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class FuelScanData(
    val totalAmount: Double? = null,
    val litersFilled: Double? = null,
    val pricePerLiter: Double? = null,
    val odometerReading: Double? = null,
    val fuelStationName: String? = null,
    val fuelDateMillis: Long? = null
) {
    fun detectedFieldCount(): Int = listOfNotNull(
        totalAmount,
        litersFilled,
        pricePerLiter,
        odometerReading,
        fuelStationName,
        fuelDateMillis
    ).size
}

data class ServiceScanData(
    val serviceCenter: String? = null,
    val cost: Double? = null,
    val odometerReading: Double? = null,
    val serviceType: String? = null,
    val serviceDateMillis: Long? = null,
    val nextServiceDateMillis: Long? = null,
    val notes: String? = null
) {
    fun detectedFieldCount(): Int = listOfNotNull(
        serviceCenter,
        cost,
        odometerReading,
        serviceType,
        serviceDateMillis,
        nextServiceDateMillis,
        notes
    ).size
}

data class ExpenseScanData(
    val amount: Double? = null,
    val category: String? = null,
    val expenseDateMillis: Long? = null,
    val notes: String? = null
) {
    fun detectedFieldCount(): Int = listOfNotNull(
        amount,
        category,
        expenseDateMillis,
        notes
    ).size
}

data class VehicleScanData(
    val vehicleNumber: String? = null,
    val brand: String? = null,
    val model: String? = null,
    val vehicleType: String? = null,
    val fuelType: String? = null,
    val purchaseDateMillis: Long? = null,
    val insuranceExpiryMillis: Long? = null,
    val pollutionExpiryMillis: Long? = null
) {
    fun detectedFieldCount(): Int = listOfNotNull(
        vehicleNumber,
        brand,
        model,
        vehicleType,
        fuelType,
        purchaseDateMillis,
        insuranceExpiryMillis,
        pollutionExpiryMillis
    ).size
}

data class DocumentScanData(
    val docType: String? = null,
    val title: String? = null,
    val expiryDateMillis: Long? = null,
    val certificateNumber: String? = null,
    val feeAmount: Double? = null
) {
    fun detectedFieldCount(): Int = listOfNotNull(
        docType,
        title,
        expiryDateMillis,
        certificateNumber,
        feeAmount
    ).size
}

object RecordImageParsers {

    private data class DateMatch(
        val startIndex: Int,
        val endIndex: Int,
        val millis: Long
    )

    private val INDIAN_STATE_CODES = setOf(
        "AP", "AR", "AS", "BR", "CG", "CH", "DD", "DL", "DN", "GA",
        "GJ", "HP", "HR", "JH", "JK", "KA", "KL", "LA", "LD", "MH",
        "ML", "MN", "MP", "MZ", "NL", "OD", "OR", "PB", "PY", "RJ",
        "SK", "TG", "TN", "TR", "TS", "UK", "UP", "WB"
    )

    private val CURRENCY_NUMBER_REGEX = Regex(
        """(?:₹|Rs\.?|INR)?\s*(\d{1,3}(?:,\d{2,3})+(?:\.\d{1,3})?|\d+(?:\.\d{1,3})?)""",
        RegexOption.IGNORE_CASE
    )

    private val EXPLICIT_CURRENCY_AMOUNT_REGEX = Regex(
        """(?:₹|Rs\.?|INR)\s*(\d{1,3}(?:,\d{2,3})+(?:\.\d{1,3})?|\d+(?:\.\d{1,3})?)(?!\s*/\s*L)""",
        RegexOption.IGNORE_CASE
    )

    private val NUMERIC_DATE_DMY_REGEX = Regex("""\b(\d{1,2})\s*[/\-.]\s*(\d{1,2})\s*[/\-.]\s*(\d{2,4})\b""")
    private val NUMERIC_DATE_YMD_REGEX = Regex("""\b(\d{4})\s*[/\-.]\s*(\d{1,2})\s*[/\-.]\s*(\d{1,2})\b""")
    private val ALPHA_DATE_DMY_REGEX = Regex(
        """\b(\d{1,2})[\s/\-.]+(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*[\s,/.\-]+(\d{2,4})\b""",
        RegexOption.IGNORE_CASE
    )
    private val ALPHA_DATE_MDY_REGEX = Regex(
        """\b(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*[\s/\-.]+(\d{1,2})[\s,/\-.]+(\d{2,4})\b""",
        RegexOption.IGNORE_CASE
    )

    // Fuel field patterns
    private val RATE_EXPLICIT_REGEX = Regex(
        """(?:UNIT\s*PRICE|U/?PRICE|SELLING\s*PRICE|FUEL\s*PRICE|FUEL\s*RATE|PROD\s*RATE|RATE\s*(?:PER|/)\s*(?:L(?:TR|ITER|ITRE)?|KG)|PRICE\s*(?:PER|/)\s*(?:L(?:TR|ITER|ITRE)?|KG)|(?:RS\.?|₹|INR)\s*/\s*(?:L(?:TR|ITER|ITRE)?|KG)|RSP|RATE)\b[^0-9\n]{0,20}?(\d+(?:\.\d{1,3})?)""",
        RegexOption.IGNORE_CASE
    )
    private val RATE_FALLBACK_PRICE_REGEX = Regex(
        """(?<!TOTAL\s)(?<!NET\s)\bPRICE\b[^0-9\n]{0,16}?(\d+(?:\.\d{1,3})?)""",
        RegexOption.IGNORE_CASE
    )
    private val RATE_AT_SYMBOL_REGEX = Regex("""@\s*(?:₹|Rs\.?|INR)?\s*(\d{2,3}(?:\.\d{1,3})?)""", RegexOption.IGNORE_CASE)

    private val VOLUME_LABEL_REGEX = Regex(
        """(?<!RATE\s)(?<!RATE/)(?<!PER\s)\b(?:VOLUME|VOL\.?|QTY\.?|QUANTITY|DISPENSED|LITRES?|LITERS?|LTRS?\.?)\b(?!\s*(?:PRICE|RATE))[^0-9\n]{0,16}?(\d+(?:\.\d{1,3})?)""",
        RegexOption.IGNORE_CASE
    )
    private val VOLUME_UNIT_AFTER_REGEX = Regex(
        """(?<!/\s?)(\d+(?:\.\d{1,3})?)\s*(?:LITRES?|LITERS?|LTRS?\.?|L\b)(?!\s*/\s*(?:MIN|HR|KM))""",
        RegexOption.IGNORE_CASE
    )

    private val TOTAL_AMOUNT_REGEX = Regex(
        """(?:NET\s*AMT|NET\s*AMOUNT|NET\s*VALUE|TOTAL\s*AMT|TOTAL\s*AMOUNT|TOTAL\s*SALE|TOTAL\s*PRICE|SALE\s*AMT|BILL\s*AMT|BILL\s*AMOUNT|GRAND\s*TOTAL|AMOUNT\s*PAID|PAYABLE|AMOUNT|AMT|SALE|TOTAL|VALUE|VAL|CASH|UPI|CARD)\b[^0-9\n]{0,18}?(\d{1,3}(?:,\d{2,3})+(?:\.\d{1,3})?|\d+(?:\.\d{1,3})?)""",
        RegexOption.IGNORE_CASE
    )

    private data class VehicleOemCatalog(
        val brand: String,
        val defaultType: String,
        val models: List<Pair<String, String>> // model keyword -> type
    )

    private val OEM_CATALOG = listOf(
        VehicleOemCatalog(
            brand = "Royal Enfield",
            defaultType = "Bike",
            models = listOf(
                "CLASSIC 350" to "Bike", "CLASSIC" to "Bike", "BULLET" to "Bike",
                "HUNTER" to "Bike", "METEOR" to "Bike", "HIMALAYAN" to "Bike",
                "INTERCEPTOR" to "Bike", "CONTINENTAL" to "Bike", "THUNDERBIRD" to "Bike"
            )
        ),
        VehicleOemCatalog(
            brand = "Maruti Suzuki",
            defaultType = "Car",
            models = listOf(
                "SWIFT" to "Car", "BALENO" to "Car", "WAGONR" to "Car", "WAGON R" to "Car",
                "ALTO" to "Car", "DZIRE" to "Car", "BREZZA" to "Car", "ERTIGA" to "Car",
                "FRONX" to "Car", "GRAND VITARA" to "Car", "CELERIO" to "Car", "IGNIS" to "Car",
                "EECO" to "Car", "CIAZ" to "Car", "XL6" to "Car"
            )
        ),
        VehicleOemCatalog(
            brand = "Hyundai",
            defaultType = "Car",
            models = listOf(
                "CRETA" to "Car", "VENUE" to "Car", "VERNA" to "Car", "I20" to "Car",
                "I10" to "Car", "GRAND I10" to "Car", "AURA" to "Car", "EXTER" to "Car",
                "ALCAZAR" to "Car", "SANTRO" to "Car", "TUCSON" to "Car"
            )
        ),
        VehicleOemCatalog(
            brand = "Tata",
            defaultType = "Car",
            models = listOf(
                "ULTRA" to "Truck", "ACE" to "Truck", "INTRA" to "Truck", "YODHA" to "Truck",
                "407" to "Truck", "PRIMA" to "Truck", "SIGNA" to "Truck",
                "NEXON" to "Car", "PUNCH" to "Car", "HARRIER" to "Car", "SAFARI" to "Car",
                "ALTROZ" to "Car", "TIAGO" to "Car", "TIGOR" to "Car", "CURVV" to "Car"
            )
        ),
        VehicleOemCatalog(
            brand = "Mahindra",
            defaultType = "Car",
            models = listOf(
                "TREO" to "Auto", "ALFA" to "Auto", "JEETO" to "Truck", "BOLERO PIKUP" to "Truck",
                "SCORPIO" to "Car", "XUV700" to "Car", "XUV300" to "Car", "XUV 3XO" to "Car",
                "THAR" to "Car", "BOLERO" to "Car", "ROXX" to "Car"
            )
        ),
        VehicleOemCatalog(
            brand = "Kia",
            defaultType = "Car",
            models = listOf("SELTOS" to "Car", "SONET" to "Car", "CARENS" to "Car", "CARNIVAL" to "Car")
        ),
        VehicleOemCatalog(
            brand = "Toyota",
            defaultType = "Car",
            models = listOf("INNOVA" to "Car", "FORTUNER" to "Car", "GLANZA" to "Car", "HYRYDER" to "Car", "TAISOR" to "Car")
        ),
        VehicleOemCatalog(
            brand = "Honda",
            defaultType = "Bike",
            models = listOf(
                "CITY" to "Car", "AMAZE" to "Car", "ELEVATE" to "Car",
                "ACTIVA" to "Bike", "SHINE" to "Bike", "UNICORN" to "Bike", "DIO" to "Bike", "HORNET" to "Bike", "SP 125" to "Bike"
            )
        ),
        VehicleOemCatalog(
            brand = "Hero",
            defaultType = "Bike",
            models = listOf("SPLENDOR" to "Bike", "HF DELUXE" to "Bike", "PASSION" to "Bike", "GLAMOUR" to "Bike", "XPULSE" to "Bike", "PLEASURE" to "Bike")
        ),
        VehicleOemCatalog(
            brand = "Bajaj",
            defaultType = "Bike",
            models = listOf(
                "RE COMPACT" to "Auto", "RE" to "Auto", "MAXIMA" to "Auto",
                "PULSAR" to "Bike", "PLATINA" to "Bike", "CT 100" to "Bike", "DOMINAR" to "Bike", "CHETAK" to "Bike"
            )
        ),
        VehicleOemCatalog(
            brand = "TVS",
            defaultType = "Bike",
            models = listOf("KING" to "Auto", "APACHE" to "Bike", "JUPITER" to "Bike", "NTORQ" to "Bike", "RAIDER" to "Bike", "IQUBE" to "Bike", "XL100" to "Bike")
        ),
        VehicleOemCatalog(
            brand = "Yamaha",
            defaultType = "Bike",
            models = listOf("FZ" to "Bike", "R15" to "Bike", "MT-15" to "Bike", "MT15" to "Bike", "RAYZR" to "Bike", "FASCINO" to "Bike")
        ),
        VehicleOemCatalog(
            brand = "Suzuki",
            defaultType = "Bike",
            models = listOf("ACCESS" to "Bike", "BURGMAN" to "Bike", "GIXXER" to "Bike", "AVENIS" to "Bike")
        ),
        VehicleOemCatalog(
            brand = "Piaggio",
            defaultType = "Auto",
            models = listOf("APE" to "Auto")
        ),
        VehicleOemCatalog(
            brand = "Ashok Leyland",
            defaultType = "Truck",
            models = listOf("DOST" to "Truck", "BADA DOST" to "Truck", "PARTNER" to "Truck", "ECOMET" to "Truck")
        ),
        VehicleOemCatalog(
            brand = "Eicher",
            defaultType = "Truck",
            models = listOf("PRO" to "Truck")
        ),
        VehicleOemCatalog(
            brand = "Ola",
            defaultType = "Bike",
            models = listOf("S1 PRO" to "Bike", "S1 AIR" to "Bike", "S1" to "Bike")
        ),
        VehicleOemCatalog(
            brand = "Ather",
            defaultType = "Bike",
            models = listOf("450X" to "Bike", "450S" to "Bike", "RIZTA" to "Bike")
        )
    )

    fun parseFuelReceiptOrMeter(lines: List<String>): FuelScanData {
        val cleaned = normalizeLines(lines)
        if (cleaned.isEmpty()) return FuelScanData()
        val joinedUpper = cleaned.joinToString("\n").uppercase(Locale.US)

        var totalAmount: Double? = null
        var litersFilled: Double? = null
        var pricePerLiter: Double? = null
        var odometerReading: Double? = null
        var fuelDateMillis: Long? = null

        val stationName = detectFuelStation(cleaned, joinedUpper)

        for (i in cleaned.indices) {
            val rawLine = cleaned[i]
            val line = normalizeNumericLine(rawLine)
            val upper = line.uppercase(Locale.US)

            if (fuelDateMillis == null) {
                fuelDateMillis = parseDateFromText(rawLine)
            }

            // Strip only specific non-fuel IDs/dates/times instead of discarding the whole line
            val cleanNumLine = stripFuelNoiseTokens(line)
            val cleanUpper = cleanNumLine.uppercase(Locale.US)

            // 1. Odometer
            if (odometerReading == null &&
                containsAny(cleanUpper, listOf("ODO", "ODOMETER", "KMS", "READING")) &&
                !cleanUpper.contains("KMPL") &&
                !cleanUpper.contains("KM/L")
            ) {
                val odoCand = extractNumbersFromLine(cleanNumLine).firstOrNull { it in 10.0..999999.0 }
                if (odoCand != null) odometerReading = odoCand
            } else if (odometerReading == null &&
                Regex("""\bKM\b""").containsMatchIn(cleanUpper) &&
                !cleanUpper.contains("KMPL")
            ) {
                val odoCand = extractNumbersFromLine(cleanNumLine).firstOrNull { it in 10.0..999999.0 }
                if (odoCand != null) odometerReading = odoCand
            }

            val hasRateLabel = containsAny(cleanUpper, listOf("RATE", "PRICE", "RSP", "RS/L", "₹/L", "INR/L", "PER LIT", "/LTR", "/L", "UNIT PRICE"))
            val hasVolLabel = containsAny(cleanUpper, listOf("VOLUME", "VOL", "QTY", "QUANTITY", "LITRE", "LITER", "LTR", "LTRS")) &&
                !containsAny(cleanUpper, listOf("RATE/", "RS/", "₹/", "PER L", "/LTR", "/L"))
            val hasAmtLabel = containsAny(cleanUpper, listOf("NET AMT", "TOTAL AMT", "TOTAL AMOUNT", "AMOUNT", "AMT", "SALE", "TOTAL", "PAYABLE", "PAID", "VALUE", "VAL", "CASH", "UPI", "CARD")) &&
                !containsAny(cleanUpper, listOf("RATE/", "RS/", "₹/", "/LTR", "/L"))
            val isMultiLabelHeader = listOf(hasRateLabel, hasVolLabel, hasAmtLabel).count { it } >= 2

            // 2. Tabular header row mapping (e.g. "PRODUCT RATE QTY AMOUNT" -> "PETROL 107.48 4.65 500.00")
            if (isMultiLabelHeader &&
                (pricePerLiter == null || litersFilled == null || totalAmount == null) &&
                i + 1 < cleaned.size &&
                extractNumbersFromLine(cleanNumLine).isEmpty()
            ) {
                val rowNums = extractNumbersFromLine(stripFuelNoiseTokens(normalizeNumericLine(cleaned[i + 1])))
                if (rowNums.size >= 2) {
                    val cols = mutableListOf<Pair<Int, String>>()
                    listOf("RATE", "PRICE", "RSP", "UNIT PRICE").mapNotNull { kw -> upper.indexOf(kw).takeIf { it >= 0 } }
                        .minOrNull()?.let { cols.add(it to "RATE") }
                    listOf("QTY", "QUANTITY", "VOL", "VOLUME", "LITRE", "LITER", "LTR").mapNotNull { kw -> upper.indexOf(kw).takeIf { it >= 0 } }
                        .minOrNull()?.let { cols.add(it to "VOL") }
                    listOf("AMT", "AMOUNT", "TOTAL", "VALUE", "SALE").mapNotNull { kw -> upper.indexOf(kw).takeIf { it >= 0 } }
                        .minOrNull()?.let { cols.add(it to "AMT") }
                    cols.sortBy { it.first }
                    if (cols.size >= 2 && cols.size <= rowNums.size) {
                        cols.forEachIndexed { idx, (_, colType) ->
                            val numVal = rowNums[idx]
                            when (colType) {
                                "RATE" -> if (pricePerLiter == null && numVal in 25.0..300.0) pricePerLiter = numVal
                                "VOL" -> if (litersFilled == null && numVal in 0.1..500.0) litersFilled = numVal
                                "AMT" -> if (totalAmount == null && numVal in 10.0..100000.0) totalAmount = numVal
                            }
                        }
                        continue
                    }
                }
            }

            // 3. Price per Liter (inline label+number, or single-label stacked value on next line)
            if (pricePerLiter == null) {
                val rateMatch = RATE_EXPLICIT_REGEX.find(cleanNumLine)
                    ?: RATE_FALLBACK_PRICE_REGEX.find(cleanNumLine)
                    ?: RATE_AT_SYMBOL_REGEX.find(cleanNumLine)
                val cand = rateMatch?.groupValues?.getOrNull(1)?.replace(",", "")?.toDoubleOrNull()
                if (cand != null && cand in 25.0..300.0) {
                    pricePerLiter = cand
                } else if (hasRateLabel) {
                    val nums = extractNumbersFromLine(cleanNumLine)
                    val rateCand = nums.firstOrNull { it in 25.0..300.0 }
                    if (rateCand != null) {
                        pricePerLiter = rateCand
                    } else if (!isMultiLabelHeader && nums.isEmpty() && i + 1 < cleaned.size) {
                        val nextLineCleaned = stripFuelNoiseTokens(normalizeNumericLine(cleaned[i + 1]))
                        val nextCand = extractNumbersFromLine(nextLineCleaned).firstOrNull { it in 25.0..300.0 }
                        if (nextCand != null && !hasDifferentFieldLabel(nextLineCleaned, exclude = "RATE")) {
                            pricePerLiter = nextCand
                        }
                    }
                }
            }

            // 4. Liters / Volume (inline label+number or number+unit, even if RATE is also on same line)
            if (litersFilled == null) {
                val volMatch = VOLUME_LABEL_REGEX.find(cleanNumLine) ?: VOLUME_UNIT_AFTER_REGEX.find(cleanNumLine)
                val cand = volMatch?.groupValues?.getOrNull(1)?.replace(",", "")?.toDoubleOrNull()
                if (cand != null && cand in 0.1..500.0) {
                    litersFilled = cand
                } else if (hasVolLabel) {
                    val nums = extractNumbersFromLine(cleanNumLine)
                    val volCand = nums.lastOrNull { it in 0.1..500.0 }
                    if (volCand != null) {
                        litersFilled = volCand
                    } else if (!isMultiLabelHeader && nums.isEmpty() && i + 1 < cleaned.size) {
                        val nextLineCleaned = stripFuelNoiseTokens(normalizeNumericLine(cleaned[i + 1]))
                        val nextCand = extractNumbersFromLine(nextLineCleaned).firstOrNull { it in 0.1..500.0 }
                        if (nextCand != null && !hasDifferentFieldLabel(nextLineCleaned, exclude = "VOL")) {
                            litersFilled = nextCand
                        }
                    }
                }
            }

            // 5. Total Amount (inline label+number, even if RATE is also on same line)
            if (totalAmount == null) {
                val amtMatch = TOTAL_AMOUNT_REGEX.find(cleanNumLine)
                val cand = amtMatch?.groupValues?.getOrNull(1)?.replace(",", "")?.toDoubleOrNull()
                if (cand != null && cand in 10.0..100000.0) {
                    totalAmount = cand
                } else if (hasAmtLabel) {
                    val nums = extractNumbersFromLine(cleanNumLine)
                    val amtCand = nums.lastOrNull { it in 10.0..100000.0 }
                    if (amtCand != null) {
                        totalAmount = amtCand
                    } else if (!isMultiLabelHeader && nums.isEmpty() && i + 1 < cleaned.size) {
                        val nextLineCleaned = stripFuelNoiseTokens(normalizeNumericLine(cleaned[i + 1]))
                        val nextCand = extractNumbersFromLine(nextLineCleaned).firstOrNull { it in 10.0..100000.0 }
                        if (nextCand != null && !hasDifferentFieldLabel(nextLineCleaned, exclude = "AMT")) {
                            totalAmount = nextCand
                        }
                    }
                }
            }
        }

        // Secondary currency-symbol fallback for totalAmount if labeled search missed it
        if (totalAmount == null) {
            val currencyCandidates = cleaned.flatMap { raw ->
                val line = stripFuelNoiseTokens(normalizeNumericLine(raw))
                if (containsAny(line.uppercase(Locale.US), listOf("RATE", "/L", "/LTR", "PER L", "DENSITY"))) {
                    emptyList()
                } else {
                    EXPLICIT_CURRENCY_AMOUNT_REGEX.findAll(line).mapNotNull {
                        it.groupValues[1].replace(",", "").toDoubleOrNull()
                    }.filter { it in 10.0..100000.0 }.toList()
                }
            }
            if (currencyCandidates.isNotEmpty()) {
                totalAmount = currencyCandidates.maxOrNull()
            }
        }

        // Validate or solve unlabeled pump dispenser LCD triples (Amount, Liters, Rate where Liters * Rate ≈ Amount)
        val hasConsistentTriple = totalAmount != null && litersFilled != null && pricePerLiter != null &&
            kotlin.math.abs((litersFilled * pricePerLiter) - totalAmount) <= kotlin.math.max(3.0, totalAmount * 0.05)

        if (!hasConsistentTriple) {
            val allNumericTokens = cleaned
                .flatMap { raw ->
                    val stripped = stripFuelNoiseTokens(normalizeNumericLine(raw))
                    val u = stripped.uppercase(Locale.US)
                    if (containsAny(u, listOf("ODO", "DENSITY", "KMPL"))) {
                        emptyList()
                    } else {
                        extractNumbersFromLine(stripped)
                    }
                }
                .distinct()

            var bestTriple: Triple<Double, Double, Double>? = null
            var bestScore = Double.MAX_VALUE
            for (r in allNumericTokens.filter { it in 35.0..250.0 }) {
                for (l in allNumericTokens.filter { it in 0.2..400.0 && it != r }) {
                    val expectedAmt = l * r
                    val matchA = allNumericTokens.firstOrNull { a ->
                        a in 20.0..100000.0 && a != r && a != l &&
                            kotlin.math.abs(a - expectedAmt) <= kotlin.math.max(2.0, expectedAmt * 0.03)
                    }
                    if (matchA != null) {
                        val diff = kotlin.math.abs(matchA - expectedAmt)
                        if (diff < bestScore) {
                            bestScore = diff
                            bestTriple = Triple(matchA, l, r)
                        }
                    }
                }
            }

            if (bestTriple != null) {
                if (totalAmount == null || litersFilled == null || pricePerLiter == null) {
                    if (totalAmount == null) totalAmount = bestTriple.first
                    if (litersFilled == null) litersFilled = bestTriple.second
                    if (pricePerLiter == null) pricePerLiter = bestTriple.third
                }
            }
        }

        // Cross-fill missing value if 2 of 3 exist
        if (totalAmount != null && pricePerLiter != null && pricePerLiter > 0 && litersFilled == null) {
            litersFilled = round2(totalAmount / pricePerLiter)
        } else if (litersFilled != null && pricePerLiter != null && pricePerLiter > 0 && totalAmount == null) {
            totalAmount = round2(litersFilled * pricePerLiter)
        } else if (totalAmount != null && litersFilled != null && litersFilled > 0 && pricePerLiter == null) {
            val computedRate = round2(totalAmount / litersFilled)
            if (computedRate in 25.0..300.0) {
                pricePerLiter = computedRate
            }
        }

        return FuelScanData(
            totalAmount = totalAmount?.let { round2(it) },
            litersFilled = litersFilled?.let { round2(it) },
            pricePerLiter = pricePerLiter?.let { round2(it) },
            odometerReading = odometerReading,
            fuelStationName = stationName,
            fuelDateMillis = fuelDateMillis
        )
    }

    private fun hasDifferentFieldLabel(line: String, exclude: String): Boolean {
        val u = line.uppercase(Locale.US)
        return when (exclude) {
            "RATE" -> containsAny(u, listOf("VOLUME", "VOL", "QTY", "AMOUNT", "AMT", "TOTAL", "SALE", "ODO"))
            "VOL" -> containsAny(u, listOf("RATE", "RSP", "AMOUNT", "AMT", "TOTAL", "SALE", "ODO"))
            "AMT" -> containsAny(u, listOf("RATE", "RSP", "VOLUME", "VOL", "QTY", "ODO"))
            else -> false
        }
    }

    private fun stripFuelNoiseTokens(line: String): String {
        var s = line
        s = NUMERIC_DATE_DMY_REGEX.replace(s, " ")
        s = NUMERIC_DATE_YMD_REGEX.replace(s, " ")
        s = ALPHA_DATE_DMY_REGEX.replace(s, " ")
        s = ALPHA_DATE_MDY_REGEX.replace(s, " ")
        s = Regex("""\b\d{1,2}\s*:\s*\d{2}(?:\s*:\s*\d{2})?\s*(?:AM|PM)?\b""", RegexOption.IGNORE_CASE).replace(s, " ")
        s = Regex("""\b(?:GSTIN|VAT|TIN|CST|CIN)\s*[:.\-]?\s*[A-Z0-9]+""", RegexOption.IGNORE_CASE).replace(s, " ")
        s = Regex("""\b(?:MOBILE|MOB|PHONE|PH|TEL)\s*(?:NO|NUM)?\s*[:.\-]?\s*\+?\d[\d\-\s]{5,}""", RegexOption.IGNORE_CASE).replace(s, " ")
        s = Regex("""\b(?:RECEIPT|BILL|INVOICE|VOUCHER|ORDER|SL|TXN|AUTH|BATCH|STAN|RRN|TRACE|APPR)\s*(?:NO|ID|CODE|#)?\.?\s*[:.\-]?\s*[A-Z0-9\-\/]+""", RegexOption.IGNORE_CASE).replace(s, " ")
        s = Regex("""\b(?:NOZZLE|PUMP|FCC|FP|BAY|DU|ATTENDANT)\s*(?:NO|ID)?\.?\s*[:.\-]?\s*[A-Z0-9]+""", RegexOption.IGNORE_CASE).replace(s, " ")
        s = Regex("""\b(?:DENSITY)\s*[:.\-]?\s*\d+(?:\.\d+)?""", RegexOption.IGNORE_CASE).replace(s, " ")
        return s
    }

    fun parseServiceBill(lines: List<String>): ServiceScanData {
        val cleaned = normalizeLines(lines)
        if (cleaned.isEmpty()) return ServiceScanData()
        val joinedUpper = cleaned.joinToString("\n").uppercase(Locale.US)

        val serviceCenter = detectMerchantHeader(
            lines = cleaned,
            preferredKeywords = listOf(
                "MOTORS", "SERVICE", "GARAGE", "WORKSHOP", "AUTO", "CAR CARE", "BIKE CARE",
                "BOSCH", "ROYAL ENFIELD", "HYUNDAI", "HONDA", "MARUTI", "TATA", "MAHINDRA",
                "HERO", "BAJAJ", "TVS", "YAMAHA", "SUZUKI", "KIA", "TOYOTA"
            )
        )

        var cost: Double? = null
        var odometer: Double? = null
        var serviceDate: Long? = null
        var nextServiceDate: Long? = null

        val highPriorityTotalKeywords = listOf("GRAND TOTAL", "NET PAYABLE", "TOTAL PAYABLE", "NET AMOUNT", "INVOICE TOTAL", "BILL AMOUNT", "FINAL AMOUNT")
        val generalTotalKeywords = listOf("TOTAL AMOUNT", "TOTAL", "PAYABLE", "AMOUNT PAID")

        // Search bottom-up for totals
        for (line in cleaned.asReversed()) {
            val normalized = normalizeNumericLine(line)
            val upper = normalized.uppercase(Locale.US)
            if (containsAny(upper, highPriorityTotalKeywords) && !upper.contains("SUBTOTAL")) {
                val cand = extractNumbersFromLine(normalized).lastOrNull { it in 20.0..500000.0 }
                if (cand != null) {
                    cost = cand
                    break
                }
            }
        }
        if (cost == null) {
            for (line in cleaned.asReversed()) {
                val normalized = normalizeNumericLine(line)
                val upper = normalized.uppercase(Locale.US)
                if (containsAny(upper, generalTotalKeywords) && !containsAny(upper, listOf("SUBTOTAL", "TAX", "GST", "DISCOUNT"))) {
                    val cand = extractNumbersFromLine(normalized).lastOrNull { it in 20.0..500000.0 }
                    if (cand != null) {
                        cost = cand
                        break
                    }
                }
            }
        }
        if (cost == null) {
            cost = cleaned
                .filter { it.contains("₹") || it.contains("Rs", ignoreCase = true) }
                .flatMap { extractNumbersFromLine(normalizeNumericLine(it)) }
                .filter { it in 20.0..500000.0 }
                .maxOrNull()
        }

        for (i in cleaned.indices) {
            val line = cleaned[i]
            val upper = line.uppercase(Locale.US)
            if (odometer == null && containsAny(upper, listOf("ODO", "ODOMETER", "KMS", "KM", "MILEAGE"))) {
                odometer = extractNumbersFromLine(normalizeNumericLine(line)).firstOrNull { it in 10.0..999999.0 }
            }
            if (nextServiceDate == null && containsAny(upper, listOf("NEXT SERVICE", "NEXT DUE", "DUE DATE", "RECALL"))) {
                nextServiceDate = extractDateForKeywords(cleaned, i, listOf("NEXT SERVICE", "NEXT DUE", "DUE DATE", "RECALL"))
            } else if (serviceDate == null && !containsAny(upper, listOf("NEXT SERVICE", "NEXT DUE", "DUE DATE"))) {
                serviceDate = parseDateFromText(line)
            }
        }

        val hasExplicitServiceKeyword = containsAny(
            joinedUpper,
            listOf("ENGINE OIL", "OIL CHANGE", "LUBRICANT", "CASTROL", "MOTUL", "OIL FILTER", "BRAKE", "CLUTCH", "PAD", "CALIPER", "SHOE", "BODY WASH", "FOAM WASH", "CAR WASH", "BIKE WASH", "POLISH", "DETAILING", "REPAIR", "OVERHAUL", "REPLACE", "BATTERY", "TYRE", "TIRE", "ALIGNMENT", "CLUTCH PLATE", "SERVICE")
        )
        val hasAnySignal = serviceCenter != null || cost != null || odometer != null || serviceDate != null || nextServiceDate != null || hasExplicitServiceKeyword

        val serviceType = when {
            containsAny(joinedUpper, listOf("ENGINE OIL", "OIL CHANGE", "LUBRICANT", "CASTROL", "MOTUL", "OIL FILTER")) -> "Engine Oil"
            containsAny(joinedUpper, listOf("BRAKE", "CLUTCH", "PAD", "CALIPER", "SHOE")) -> "Brake/Clutch"
            containsAny(joinedUpper, listOf("BODY WASH", "FOAM WASH", "CAR WASH", "BIKE WASH", "POLISH", "DETAILING")) -> "Body Wash"
            containsAny(joinedUpper, listOf("REPAIR", "OVERHAUL", "REPLACE", "BATTERY", "TYRE", "TIRE", "ALIGNMENT", "CLUTCH PLATE")) -> "Repair"
            hasAnySignal -> "General"
            else -> null
        }

        val noteLines = cleaned.filter { line ->
            val u = line.uppercase(Locale.US)
            containsAny(u, listOf("OIL", "FILTER", "BRAKE", "CLUTCH", "CHAIN", "WASH", "ALIGN", "BALANC", "PLUG", "BATTERY", "TYRE", "LABOR", "LABOUR", "INSPECTION", "COOLANT", "WIPER", "BULB"))
        }.take(3)
        val notes = if (noteLines.isNotEmpty()) {
            noteLines.joinToString("; ").take(180)
        } else {
            serviceCenter?.let { "Scanned bill from $it" }
        }

        return ServiceScanData(
            serviceCenter = serviceCenter,
            cost = cost?.let { round2(it) },
            odometerReading = odometer,
            serviceType = serviceType,
            serviceDateMillis = serviceDate,
            nextServiceDateMillis = nextServiceDate,
            notes = notes
        )
    }

    fun parseExpenseReceipt(lines: List<String>): ExpenseScanData {
        val cleaned = normalizeLines(lines)
        if (cleaned.isEmpty()) return ExpenseScanData()
        val joinedUpper = cleaned.joinToString("\n").uppercase(Locale.US)

        var amount: Double? = null
        var expenseDate: Long? = null

        for (line in cleaned.asReversed()) {
            val normalized = normalizeNumericLine(line)
            val upper = normalized.uppercase(Locale.US)
            if (containsAny(upper, listOf("GRAND TOTAL", "NET TOTAL", "TOTAL AMOUNT", "TOTAL", "PAID", "FARE", "AMOUNT", "FEE")) &&
                !containsAny(upper, listOf("SUBTOTAL", "GSTIN", "TXN")) &&
                !Regex("""\b(TXN|ORDER|RECEIPT|BILL|REF)\s*ID\b""").containsMatchIn(upper)
            ) {
                val cand = extractNumbersFromLine(normalized).lastOrNull { it in 5.0..200000.0 }
                if (cand != null) {
                    amount = cand
                    break
                }
            }
        }
        if (amount == null) {
            amount = cleaned
                .filterNot { line ->
                    val u = line.uppercase(Locale.US)
                    containsAny(u, listOf("GSTIN", "PHONE", "MOB", "TEL", "DATE", "TIME")) ||
                        (parseDateFromText(line) != null && !containsAny(u, listOf("TOTAL", "PAID", "AMOUNT", "FARE", "FEE", "RS", "₹")))
                }
                .flatMap { extractNumbersFromLine(normalizeNumericLine(it)) }
                .filter { it in 5.0..200000.0 }
                .maxOrNull()
        }

        for (line in cleaned) {
            if (expenseDate == null) {
                expenseDate = parseDateFromText(line)
            }
        }

        val header = detectMerchantHeader(
            lines = cleaned,
            preferredKeywords = listOf("TOLL", "PLAZA", "PARKING", "MOTORS", "WASH", "SPA", "ACCESSORIES", "INSURANCE", "PETROL", "FUELS", "SERVICE")
        )

        val matchedCategory = when {
            containsAny(joinedUpper, listOf("TOLL", "PLAZA", "FASTAG", "NHAI", "NETC", "HIGHWAY")) -> "Toll"
            containsAny(joinedUpper, listOf("PARKING", "VALET", "PARKING LOT")) -> "Parking"
            containsAny(joinedUpper, listOf("WASH", "FOAM", "SPA", "POLISH", "DETAILING", "CLEAN")) -> "Washing"
            containsAny(joinedUpper, listOf("HELMET", "ACCESSOR", "SEAT COVER", "MAT", "MOUNT", "COVER", "GLOVE", "SPEAKER")) -> "Accessories"
            containsAny(joinedUpper, listOf("INSURANCE", "POLICY", "PREMIUM", "ACKO", "ICICI", "HDFC ERGO", "BAJAJ ALLIANZ", "NEW INDIA")) -> "Insurance"
            containsAny(joinedUpper, listOf("PETROL", "DIESEL", "CNG", "FUEL", "INDIAN OIL", "IOCL", "HPCL", "BPCL", "SHELL", "JIO-BP", "NAYARA")) -> "Fuel"
            containsAny(joinedUpper, listOf("SERVICE", "GARAGE", "MOTORS", "WORKSHOP", "ENGINE OIL", "REPAIR")) -> "Service"
            else -> null
        }

        val hasAnySignal = amount != null || expenseDate != null || header != null || matchedCategory != null
        val category = matchedCategory ?: if (hasAnySignal) "Miscellaneous" else null
        val notes = if (header != null && category != null) "$header ($category receipt)" else null

        return ExpenseScanData(
            amount = amount?.let { round2(it) },
            category = category,
            expenseDateMillis = expenseDate,
            notes = notes
        )
    }

    fun parseVehicleInfo(lines: List<String>): VehicleScanData {
        val cleaned = normalizeLines(lines)
        if (cleaned.isEmpty()) return VehicleScanData()
        val joinedUpper = cleaned.joinToString("\n").uppercase(Locale.US)

        val vehicleNumber = extractIndianRegistrationNumber(cleaned)

        var matchedBrand: String? = null
        var matchedModel: String? = null
        var matchedType: String? = null

        for (oem in OEM_CATALOG) {
            val brandMatches = joinedUpper.contains(oem.brand.uppercase(Locale.US))
            for ((modelKeyword, modelType) in oem.models) {
                val pattern = Regex("""\b${Regex.escape(modelKeyword)}\b""")
                if (pattern.containsMatchIn(joinedUpper)) {
                    matchedBrand = oem.brand
                    matchedModel = modelKeyword.split(" ").joinToString(" ") { part ->
                        part.lowercase(Locale.US).replaceFirstChar { it.uppercaseChar() }
                    }
                    matchedType = modelType
                    break
                }
            }
            if (matchedModel != null) break
            if (brandMatches && matchedBrand == null) {
                matchedBrand = oem.brand
                matchedType = oem.defaultType
            }
        }

        // RC card Maker / Model explicit label fallback if catalog didn't find model
        if (matchedModel == null || matchedBrand == null) {
            for (line in cleaned) {
                val upper = line.uppercase(Locale.US)
                if (matchedBrand == null && containsAny(upper, listOf("MAKER", "MFR", "MANUFACTURER"))) {
                    val value = extractAfterColonOrLabel(line, listOf("MAKER'S NAME", "MAKER NAME", "MAKER", "MFR", "MANUFACTURER"))
                    if (!value.isNullOrBlank()) matchedBrand = value.take(32)
                }
                if (matchedModel == null && containsAny(upper, listOf("MODEL", "MAKER CLASS", "VEH MODEL"))) {
                    val value = extractAfterColonOrLabel(line, listOf("MODEL NAME", "MODEL", "VEH MODEL"))
                    if (!value.isNullOrBlank()) matchedModel = value.take(36)
                }
            }
        }

        if (matchedType == null) {
            matchedType = when {
                containsAny(joinedUpper, listOf("2WN", "2W", "MCWG", "M-CYCLE", "MOTOR CYCLE", "MOTORCYCLE", "SCOOTER", "BIKE", "2 WHEELER", "TWO WHEELER")) -> "Bike"
                containsAny(joinedUpper, listOf("3WT", "THREE WHEELER", "AUTO RICKSHAW", "AUTORICKSHAW")) -> "Auto"
                containsAny(joinedUpper, listOf("HGV", "LGV", "MGV", "GOODS CARRIER", "TRUCK", "TIPPER", "COMMERCIAL VEHICLE")) -> "Truck"
                containsAny(joinedUpper, listOf("LMV", "MOTOR CAR", "SUV", "SEDAN", "HATCHBACK", "CAR", "4 WHEELER", "FOUR WHEELER")) -> "Car"
                else -> null
            }
        }

        val fuelType = when {
            containsAny(joinedUpper, listOf("PETROL/CNG", "CNG")) -> "CNG"
            containsAny(joinedUpper, listOf("ELECTRIC", "BOV", "BATTERY OPERATED")) ||
                Regex("""\bEV\b""").containsMatchIn(joinedUpper) -> "Electric"
            containsAny(joinedUpper, listOf("HYBRID", "STRONG HYBRID")) -> "Hybrid"
            containsAny(joinedUpper, listOf("DIESEL", "DSL")) -> "Diesel"
            containsAny(joinedUpper, listOf("PETROL", "GASOLINE")) ||
                Regex("""\bMS\b""").containsMatchIn(joinedUpper) -> "Petrol"
            else -> null
        }

        val isPucDocument = isPucCertificateText(joinedUpper)
        val isInsuranceDocument = containsAny(joinedUpper, listOf("MOTOR INSURANCE", "POLICY SCHEDULE", "CERTIFICATE OF INSURANCE", "INSURANCE POLICY", "INSURER", "IDV", "PREMIUM")) && !isPucDocument

        var purchaseDate: Long? = null
        var insuranceExpiry: Long? = null
        var pollutionExpiry: Long? = null

        val pucExpiryKeywords = listOf(
            "PUCC UPTO", "PUC UPTO", "PUCC VALID UPTO", "PUC VALID UPTO", "POLLUTION", "PUCC", "PUC", "EMISSION"
        )
        val genericValidityKeywords = listOf(
            "VALID UPTO", "VALID UP TO", "VALIDITY UPTO", "VALIDITY DATE", "VALIDITY",
            "VALID TILL", "VAL UPTO", "VAL. UPTO", "EXPIRY DATE", "DATE OF EXPIRY",
            "EXPIRY", "EXP. DATE", "EXP DATE", "NEXT PUC", "DUE DATE"
        )
        val insuranceKeywords = listOf(
            "INSURANCE UPTO", "INSURANCE", "INS UPTO", "INS. UPTO", "POLICY EXP", "POLICY END", "POLICY VALID"
        )
        val regDateKeywords = listOf(
            "REGN DATE", "REGN. DATE", "REG DATE", "REG. DATE", "REGISTRATION DATE",
            "DATE OF REG", "PURCHASE", "MFG"
        )

        for (i in cleaned.indices) {
            val line = cleaned[i]
            val upper = line.uppercase(Locale.US)

            if (pollutionExpiry == null && containsAny(upper, pucExpiryKeywords)) {
                val dateVal = extractDateForKeywords(cleaned, i, pucExpiryKeywords + genericValidityKeywords)
                if (dateVal != null) {
                    pollutionExpiry = dateVal
                    continue
                }
            }

            if (insuranceExpiry == null && containsAny(upper, insuranceKeywords)) {
                val dateVal = extractDateForKeywords(cleaned, i, insuranceKeywords + genericValidityKeywords)
                if (dateVal != null) {
                    insuranceExpiry = dateVal
                    continue
                }
            }

            if (containsAny(upper, genericValidityKeywords)) {
                val dateVal = extractDateForKeywords(cleaned, i, genericValidityKeywords)
                if (dateVal != null) {
                    when {
                        isPucDocument && pollutionExpiry == null -> pollutionExpiry = dateVal
                        isInsuranceDocument && insuranceExpiry == null -> insuranceExpiry = dateVal
                        !isPucDocument &&
                            !containsAny(upper, listOf("REG", "FITNESS", "TAX", "PERMIT", "PUC", "POLLUTION", "EMISSION")) &&
                            insuranceExpiry == null -> insuranceExpiry = dateVal
                    }
                    continue
                }
            }

            if (purchaseDate == null && containsAny(upper, regDateKeywords)) {
                val dateVal = extractDateForKeywords(cleaned, i, regDateKeywords)
                if (dateVal != null) {
                    purchaseDate = dateVal
                }
            }
        }

        // PUC fallback: if OCR garbled the "Valid Upto" label, pick the latest date from the PUC certificate
        // (on PUC certs, Test Date is earlier and Valid Upto is +6/+12 months later)
        if (isPucDocument && pollutionExpiry == null) {
            pollutionExpiry = findFallbackPucExpiryDate(cleaned)
        }

        return VehicleScanData(
            vehicleNumber = vehicleNumber,
            brand = matchedBrand,
            model = matchedModel,
            vehicleType = matchedType,
            fuelType = fuelType,
            purchaseDateMillis = purchaseDate,
            insuranceExpiryMillis = insuranceExpiry,
            pollutionExpiryMillis = pollutionExpiry
        )
    }

    /**
     * Parses uploaded / photographed Vault documents (PUC Certificate, Insurance Policy, RC, License, Service Bill)
     * to automatically fill Expiry Date, Document Type, Title, Certificate/Policy Number, and Fee.
     */
    fun parseDocumentInfo(lines: List<String>, hintDocType: String? = null): DocumentScanData {
        val cleaned = normalizeLines(lines)
        if (cleaned.isEmpty()) return DocumentScanData()
        val joinedUpper = cleaned.joinToString("\n").uppercase(Locale.US)

        val isPuc = isPucCertificateText(joinedUpper)
        val isInsurance = !isPuc && containsAny(
            joinedUpper,
            listOf("INSURANCE", "POLICY SCHEDULE", "POLICY NO", "IDV", "PREMIUM", "THIRD PARTY", "OWN DAMAGE", "ACKO", "HDFC ERGO", "ICICI LOMBARD", "BAJAJ ALLIANZ", "NEW INDIA", "UNITED INDIA", "ORIENTAL", "TATA AIG", "RELIANCE GENERAL")
        )
        val isRc = !isPuc && !isInsurance && containsAny(
            joinedUpper,
            listOf("CERTIFICATE OF REGISTRATION", "FORM 23", "FORM 23A", "REGN NO", "CHASSIS", "ENGINE NO", "MAKER'S NAME", "REGISTERING AUTHORITY")
        )
        val isLicense = !isPuc && !isInsurance && !isRc && containsAny(
            joinedUpper,
            listOf("DRIVING LICENCE", "DRIVING LICENSE", "DL NO", "TRANSPORT", "NON-TRANSPORT", "COV")
        )

        val detectedDocType = when {
            isPuc -> "Pollution Certificate"
            isInsurance -> "Insurance"
            isRc -> "RC"
            isLicense -> "License"
            hintDocType?.contains("Pollution", ignoreCase = true) == true -> "Pollution Certificate"
            else -> null
        }

        val effectiveDocType = detectedDocType ?: hintDocType ?: ""
        val treatAsPuc = isPuc || effectiveDocType.contains("Pollution", ignoreCase = true) || effectiveDocType.contains("PUC", ignoreCase = true)

        val expiryKeywords = listOf(
            "VALID UPTO", "VALID UP TO", "VALIDITY UPTO", "VALIDITY DATE", "VALIDITY",
            "VALID TILL", "VAL UPTO", "VAL. UPTO", "PUCC UPTO", "PUC UPTO",
            "INSURANCE UPTO", "INS UPTO", "INS. UPTO",
            "POLICY EXP", "POLICY END", "EXPIRY DATE", "DATE OF EXPIRY", "EXPIRY",
            "EXP. DATE", "EXP DATE", "NEXT PUC", "DUE DATE", "TAX UPTO", "REGN VALIDITY",
            "VALID TO", "TO DATE"
        )

        var expiryDate: Long? = null
        for (i in cleaned.indices) {
            val upper = cleaned[i].uppercase(Locale.US)
            if (containsAny(upper, expiryKeywords)) {
                // Skip lines that are exclusively test/issue date unless the same line ALSO mentions validity/upto
                val isOnlyIssueDate = containsAny(upper, listOf("DATE OF TEST", "TEST DATE", "TESTING DATE", "ISSUE DATE", "DATE OF ISSUE", "REGN DATE")) &&
                    !containsAny(upper, listOf("VALID", "UPTO", "TILL", "EXP", "DUE"))
                if (isOnlyIssueDate) continue

                val cand = extractDateForKeywords(cleaned, i, expiryKeywords)
                if (cand != null) {
                    expiryDate = cand
                    break
                }
            }
        }

        // Insurance period range: "Period of Insurance: 12/08/2025 to 11/08/2026"
        if (expiryDate == null) {
            for (line in cleaned) {
                val upper = line.uppercase(Locale.US)
                if (containsAny(upper, listOf("PERIOD OF INSURANCE", "POLICY PERIOD", "COVER PERIOD", "VALID FROM", "FROM"))) {
                    val dates = extractDatesWithPositions(line)
                    if (dates.size >= 2) {
                        expiryDate = dates.maxOf { it.millis }
                        break
                    }
                }
            }
        }

        // Fallback when OCR garbled labels on a PUC or document image
        if (expiryDate == null) {
            expiryDate = if (treatAsPuc) {
                findFallbackPucExpiryDate(cleaned)
            } else {
                findLatestDocumentDate(cleaned)
            }
        }

        var certNo: String? = null
        val certRegex = Regex(
            """(?:PUCC?\s*(?:SL\.?\s*)?NO|CERTIFICATE\s*(?:SL\.?\s*)?NO|POLICY\s*NO|SL\.?\s*NO|DL\s*NO)\.?\s*[:\-]?\s*([A-Z0-9\-\/]{5,24})""",
            RegexOption.IGNORE_CASE
        )
        for (line in cleaned) {
            val m = certRegex.find(line)
            if (m != null) {
                certNo = m.groupValues[1].trim()
                break
            }
        }

        var feeAmount: Double? = null
        for (line in cleaned) {
            val normalized = normalizeNumericLine(line)
            val upper = normalized.uppercase(Locale.US)
            if (containsAny(upper, listOf("FEE", "PREMIUM", "TOTAL", "CHARGES", "AMOUNT", "PAID")) &&
                !containsAny(upper, listOf("IDV", "SUM INSURED", "DECLARED VALUE"))
            ) {
                val cand = extractNumbersFromLine(normalized).lastOrNull { it in 20.0..150000.0 }
                if (cand != null) {
                    feeAmount = cand
                    break
                }
            }
        }

        val plate = extractIndianRegistrationNumber(cleaned)
        val title = when (detectedDocType) {
            "Pollution Certificate" -> if (plate != null) "PUC Certificate ($plate)" else "PUC Certificate"
            "Insurance" -> if (plate != null) "Insurance Policy ($plate)" else "Vehicle Insurance"
            "RC" -> if (plate != null) "RC Copy ($plate)" else "Registration Certificate (RC)"
            "License" -> "Driving License"
            else -> null
        }

        return DocumentScanData(
            docType = detectedDocType,
            title = title,
            expiryDateMillis = expiryDate,
            certificateNumber = certNo,
            feeAmount = feeAmount?.let { round2(it) }
        )
    }

    private fun isPucCertificateText(joinedUpper: String): Boolean {
        val hasPucSignals = containsAny(
            joinedUpper,
            listOf(
                "PUCC", "PUC CERTIFICATE", "POLLUTION UNDER CONTROL", "EMISSION TEST",
                "FORM 59", "CARBON MONOXIDE", "HYDROCARBON", "SMOKE DENSITY",
                "POLLUTION CERTIFICATE", "PUC CENTRE", "PUC CENTER", "IDLE EMISSION"
            )
        ) || Regex("""\bPUC\b""").containsMatchIn(joinedUpper)
        val isRcOrInsurance = containsAny(joinedUpper, listOf("CERTIFICATE OF REGISTRATION", "POLICY SCHEDULE", "MOTOR INSURANCE POLICY"))
        return hasPucSignals && !isRcOrInsurance
    }

    private fun extractDateForKeywords(lines: List<String>, lineIndex: Int, keywords: List<String>): Long? {
        val line = lines[lineIndex]
        val upper = line.uppercase(Locale.US)
        val kwPos = keywords.mapNotNull { kw -> upper.indexOf(kw).takeIf { it >= 0 } }.minOrNull() ?: 0

        val datesOnLine = extractDatesWithPositions(line)
        if (datesOnLine.isNotEmpty()) {
            // Prefer first date at or after the matched keyword (handles "Test Date: 29/11/2025  Valid Upto: 28/05/2026")
            val afterKw = datesOnLine.firstOrNull { it.startIndex >= kwPos }
            if (afterKw != null) return afterKw.millis
            // Otherwise if multiple dates exist on this validity line, take the latest
            return datesOnLine.maxOf { it.millis }
        }

        // Check next 1-2 lines when label is stacked above value or in a table header row
        for (offset in 1..2) {
            val nextIdx = lineIndex + offset
            if (nextIdx >= lines.size) break
            val nextLine = lines[nextIdx]
            val nextUpper = nextLine.uppercase(Locale.US)

            // Stop looking ahead if the next line starts an unrelated section (and doesn't contain our keywords)
            if (offset == 2 && extractDatesWithPositions(lines[lineIndex + 1]).isEmpty() &&
                containsAny(nextUpper, listOf("CHASSIS", "ENGINE", "OWNER", "ADDRESS", "VEHICLE"))
            ) {
                break
            }

            val nextDates = extractDatesWithPositions(nextLine)
            if (nextDates.isNotEmpty()) {
                // If lineIndex was a multi-column header like "Date of Test   Time   Valid Upto",
                // the expiry date is the rightmost/latest date in nextLine.
                return if (nextDates.size >= 2) {
                    nextDates.maxOf { it.millis }
                } else {
                    nextDates.first().millis
                }
            }
        }
        return null
    }

    private fun findFallbackPucExpiryDate(lines: List<String>): Long? {
        var explicitTestDate: Long? = null
        val nonTestDates = mutableListOf<Long>()
        val allDates = mutableListOf<Long>()

        for (line in lines) {
            val upper = line.uppercase(Locale.US)
            if (containsAny(upper, listOf("REGN", "REG DATE", "MFG", "DOB", "BIRTH"))) continue
            val dates = extractDatesWithPositions(line).map { it.millis }
            if (dates.isEmpty()) continue
            allDates.addAll(dates)
            val isTestLine = containsAny(upper, listOf("TEST DATE", "DATE OF TEST", "TESTING DATE", "TESTED ON")) &&
                !containsAny(upper, listOf("VALID", "UPTO", "TILL", "EXP", "DUE"))
            if (isTestLine) {
                explicitTestDate = dates.minOrNull()
            } else {
                nonTestDates.addAll(dates)
            }
        }

        if (nonTestDates.isNotEmpty()) {
            return nonTestDates.maxOrNull()
        }
        // Only return from allDates if there are multiple distinct dates (later one is validity, earlier is test date)
        if (allDates.size >= 2) {
            val maxDate = allDates.maxOrNull()
            if (explicitTestDate == null || (maxDate != null && maxDate > explicitTestDate)) {
                return maxDate
            }
        }
        return null
    }

    private fun findLatestDocumentDate(lines: List<String>): Long? {
        val candidateDates = mutableListOf<Long>()
        for (line in lines) {
            val upper = line.uppercase(Locale.US)
            if (containsAny(upper, listOf("DOB", "BIRTH", "MFG", "MANUFACTUR", "REGN DATE", "REG DATE", "ISSUE DATE"))) {
                continue
            }
            candidateDates.addAll(extractDatesWithPositions(line).map { it.millis })
        }
        return if (candidateDates.size >= 2) candidateDates.maxOrNull() else candidateDates.firstOrNull()
    }

    internal fun extractIndianRegistrationNumber(lines: List<String>): String? {
        val bhRegex = Regex("""\b(\d{2})[\s\-]*BH[\s\-]*(\d{4})[\s\-]*([A-Z]{1,2})\b""")
        val rtoRegex = Regex("""\b([A-Z]{2})[\s\-]*(\d{1,2})[\s\-]*([A-Z]{1,3})[\s\-]*(\d{1,4})\b""")

        // Pass 1: Direct match across lines
        for (line in lines) {
            val upper = line.uppercase(Locale.US).replace(Regex("""\bIND\b"""), " ").trim()
            if (upper.contains("GSTIN") || upper.contains("CHASSIS") || upper.contains("ENGINE NO")) continue

            bhRegex.find(upper)?.let { m ->
                return "${m.groupValues[1]}BH${m.groupValues[2]}${m.groupValues[3]}"
            }
            for (m in rtoRegex.findAll(upper)) {
                val state = m.groupValues[1]
                if (state in INDIAN_STATE_CODES) {
                    val dist = m.groupValues[2].padStart(2, '0')
                    val series = m.groupValues[3]
                    val num = m.groupValues[4].padStart(4, '0')
                    return "$state$dist$series$num"
                }
            }
        }

        // Pass 2: Handle multi-line / OCR lookalike number plate snapshots (e.g. "T5 09 EX" + "4589" or "TS O9 EX 4589")
        val combinedCompact = lines
            .filterNot { containsAny(it.uppercase(Locale.US), listOf("GSTIN", "CHASSIS", "ENGINE", "MOBILE", "PHONE")) }
            .joinToString(" ")
            .uppercase(Locale.US)
            .replace(Regex("""\bIND\b"""), " ")

        val fuzzyPlateRegex = Regex("""\b([A-Z0-9]{2})[\s\-]*([A-Z0-9]{2})[\s\-]*([A-Z0-9]{1,3})[\s\-]*([A-Z0-9]{4})\b""")
        for (m in fuzzyPlateRegex.findAll(combinedCompact)) {
            val rawState = fixLetters(m.groupValues[1])
            val rawDist = fixDigits(m.groupValues[2])
            val rawSeries = fixLetters(m.groupValues[3])
            val rawNum = fixDigits(m.groupValues[4])
            if (rawState in INDIAN_STATE_CODES &&
                rawDist.all { it.isDigit() } &&
                rawSeries.all { it.isLetter() } &&
                rawNum.all { it.isDigit() }
            ) {
                return "$rawState$rawDist$rawSeries$rawNum"
            }
        }

        return null
    }

    private fun fixDigits(token: String): String = token
        .replace('O', '0')
        .replace('D', '0')
        .replace('Q', '0')
        .replace('I', '1')
        .replace('L', '1')
        .replace('Z', '2')
        .replace('S', '5')
        .replace('B', '8')

    private fun fixLetters(token: String): String = token
        .replace('0', 'O')
        .replace('1', 'I')
        .replace('5', 'S')
        .replace('8', 'B')
        .replace('2', 'Z')

    private fun detectFuelStation(lines: List<String>, joinedUpper: String): String? {
        // Normalize dots/lookalikes so "I.O.C.L", "INDIAN 0IL", "H.P.C.L", "B.P.C.L" match reliably
        val normalizedBrandText = joinedUpper
            .replace("I.O.C.L", "IOCL")
            .replace("H.P.C.L", "HPCL")
            .replace("B.P.C.L", "BPCL")
            .replace("H.P.", "HP ")
            .replace("0", "O")
            .replace("1", "I")

        return when {
            containsAny(
                normalizedBrandText,
                listOf("INDIAN OIL", "INDIANOIL", "IOCL", "INDANE", "XP95", "XP 95", "XP100", "XTRAPREMIUM", "XTRAMILE", "SERVO", "SWAGAT")
            ) || Regex("""\bIOC\b""").containsMatchIn(normalizedBrandText) -> "Indian Oil"

            containsAny(
                normalizedBrandText,
                listOf("BHARAT PETROLEUM", "BHARATPETROLEUM", "BHARAT PETRO", "BPCL", "PURE FOR SURE", "SPEED 97", "HI SPEED", "HI-SPEED", "SMARTFLEET", "HELLO BPCL")
            ) || Regex("""\bBPC\b""").containsMatchIn(normalizedBrandText) -> "Bharat Petroleum"

            containsAny(
                normalizedBrandText,
                listOf("HINDUSTAN PETROLEUM", "HINDUSTAN PETRO", "HPCL", "HP PETROL", "HP AUTO", "HP FUEL", "HP PAY", "HPPAY", "CLUB HP", "POWER 95", "POWER95", "PO95", "TURBOJET", "DRIVETRACK", "DRIVE TRACK")
            ) || Regex("""\bHPCL?\b""").containsMatchIn(normalizedBrandText) ||
                Regex("""\bHP\b""").containsMatchIn(joinedUpper) -> "HP"

            containsAny(normalizedBrandText, listOf("SHELL INDIA", "V-POWER", "VPOWER", "FUELSAVE")) ||
                Regex("""\bSHELL\b""").containsMatchIn(normalizedBrandText) -> "Shell"

            containsAny(normalizedBrandText, listOf("JIO-BP", "JIO BP", "JIOBP", "RELIANCE PETROLEUM", "RELIANCE")) ||
                Regex("""\bJIO\b""").containsMatchIn(normalizedBrandText) -> "Jio-bp"

            containsAny(normalizedBrandText, listOf("NAYARA", "ESSAR")) -> "Nayara"

            else -> detectMerchantHeader(lines, listOf("PETROL", "PETROLEUM", "FUEL", "FILLING", "ENERGY", "SERVICE STATION", "AUTO CARE", "PUMP"))
        }
    }

    private fun detectMerchantHeader(lines: List<String>, preferredKeywords: List<String>): String? {
        val ignoredPrefixes = listOf(
            "TAX INVOICE", "INVOICE", "CASH MEMO", "CASH BILL", "SALE RECEIPT", "RECEIPT", "BILL",
            "WELCOME", "THANK YOU", "VISIT AGAIN", "SAVE FUEL", "SAVE PAPER", "PRINT",
            "DUPLICATE", "ORIGINAL", "CUSTOMER COPY", "DEALER COPY", "GSTIN", "TIN", "CIN", "VAT",
            "DATE", "TIME", "GOVT", "GOVERNMENT", "SL.NO", "SL NO", "TXN", "VEHICLE NO", "VEH NO",
            "NOZZLE", "PUMP", "PRODUCT", "ATTENDANT", "RATE", "VOLUME", "AMOUNT"
        )
        for (line in lines.take(6)) {
            val upper = line.uppercase(Locale.US)
            if (ignoredPrefixes.any { upper.startsWith(it) || upper == it }) continue
            if (containsAny(upper, preferredKeywords) && line.length in 3..48) {
                return line.trim()
            }
        }
        return lines.take(4).firstOrNull { line ->
            val upper = line.uppercase(Locale.US)
            line.length in 4..44 &&
                line.any { it.isLetter() } &&
                ignoredPrefixes.none { upper.startsWith(it) || upper == it } &&
                !upper.startsWith("PH") &&
                !upper.startsWith("TEL") &&
                !upper.startsWith("MOB") &&
                parseDateFromText(line) == null
        }?.trim()
    }

    internal fun parseDateFromText(text: String): Long? {
        return extractDatesWithPositions(text).firstOrNull()?.millis
    }

    private fun extractDatesWithPositions(text: String): List<DateMatch> {
        val normalized = normalizeDateLookalikes(text)
        val matches = mutableListOf<DateMatch>()

        // 1. dd/MM/yyyy or dd-MM-yyyy or dd.MM.yyyy
        for (m in NUMERIC_DATE_DMY_REGEX.findAll(normalized)) {
            val d = m.groupValues[1].toIntOrNull() ?: continue
            val mo = m.groupValues[2].toIntOrNull() ?: continue
            var y = m.groupValues[3].toIntOrNull() ?: continue
            if (y < 100) y += 2000
            val millis = validCalendarMillis(y, mo, d) ?: continue
            matches.add(DateMatch(m.range.first, m.range.last + 1, millis))
        }

        // 2. yyyy-MM-dd
        for (m in NUMERIC_DATE_YMD_REGEX.findAll(normalized)) {
            if (matches.any { m.range.first < it.endIndex && m.range.last + 1 > it.startIndex }) continue
            val y = m.groupValues[1].toIntOrNull() ?: continue
            val mo = m.groupValues[2].toIntOrNull() ?: continue
            val d = m.groupValues[3].toIntOrNull() ?: continue
            val millis = validCalendarMillis(y, mo, d) ?: continue
            matches.add(DateMatch(m.range.first, m.range.last + 1, millis))
        }

        // 3. dd MMM yyyy / dd-MMM-yyyy / dd/MMM/yyyy
        for (m in ALPHA_DATE_DMY_REGEX.findAll(normalized)) {
            val dayStr = m.groupValues[1]
            val monthStr = m.groupValues[2].take(3)
            var yearStr = m.groupValues[3]
            if (yearStr.length == 2) yearStr = "20$yearStr"
            val millis = parseAlphaDate("$dayStr $monthStr $yearStr") ?: continue
            matches.add(DateMatch(m.range.first, m.range.last + 1, millis))
        }

        // 4. MMM dd, yyyy
        for (m in ALPHA_DATE_MDY_REGEX.findAll(normalized)) {
            if (matches.any { m.range.first < it.endIndex && m.range.last + 1 > it.startIndex }) continue
            val monthStr = m.groupValues[1].take(3)
            val dayStr = m.groupValues[2]
            var yearStr = m.groupValues[3]
            if (yearStr.length == 2) yearStr = "20$yearStr"
            val millis = parseAlphaDate("$dayStr $monthStr $yearStr") ?: continue
            matches.add(DateMatch(m.range.first, m.range.last + 1, millis))
        }

        return matches.sortedBy { it.startIndex }
    }

    private fun parseAlphaDate(formatted: String): Long? {
        return try {
            val sdf = SimpleDateFormat("dd MMM yyyy", Locale.US).apply {
                isLenient = false
            }
            val parsed = sdf.parse(formatted) ?: return null
            val cal = Calendar.getInstance().apply {
                time = parsed
                set(Calendar.HOUR_OF_DAY, 10)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val year = cal.get(Calendar.YEAR)
            if (year in 1995..2045) cal.timeInMillis else null
        } catch (_: Exception) {
            null
        }
    }

    private fun normalizeDateLookalikes(text: String): String {
        // Fix OCR O->0 inside numeric date tokens like "28-O5-2O26" or "O5/08/2026" without altering month words
        return Regex("""[0-9Oo]{1,4}\s*[/\-.]\s*[0-9Oo]{1,2}\s*[/\-.]\s*[0-9Oo]{2,4}""").replace(text) { m ->
            m.value.replace('O', '0').replace('o', '0')
        }
    }

    private fun validCalendarMillis(year: Int, month1Based: Int, day: Int): Long? {
        if (year !in 1995..2045 || month1Based !in 1..12 || day !in 1..31) return null
        return try {
            val cal = Calendar.getInstance()
            cal.isLenient = false
            cal.set(Calendar.YEAR, year)
            cal.set(Calendar.MONTH, month1Based - 1)
            cal.set(Calendar.DAY_OF_MONTH, day)
            cal.set(Calendar.HOUR_OF_DAY, 10)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            cal.timeInMillis
        } catch (_: Exception) {
            null
        }
    }

    private fun extractAfterColonOrLabel(line: String, labels: List<String>): String? {
        if (line.contains(':')) {
            val after = line.substringAfter(':').trim()
            if (after.length >= 2) return after
        }
        val upper = line.uppercase(Locale.US)
        for (lbl in labels) {
            val idx = upper.indexOf(lbl)
            if (idx >= 0) {
                val after = line.substring(idx + lbl.length).trim(' ', ':', '-')
                if (after.length >= 2) return after
            }
        }
        return null
    }

    internal fun normalizeNumericLine(line: String): String {
        var s = line
        // Fix spaces around decimal point: "107 . 48" or "107. 48" -> "107.48"
        s = Regex("""(\d)\s*\.\s*(\d)""").replace(s, "$1.$2")
        // Fix comma used as decimal point (e.g. "107,48" or "13,95") without breaking "1,355.63" or "1,500"
        s = Regex("""(?<![,\d])(\d+),(\d{1,2})(?![\d.])""").replace(s, "$1.$2")
        // Fix O/o misread as 0 inside numeric tokens containing at least one digit (e.g. "5OO.00" -> "500.00")
        s = Regex("""\b[0-9Oo.,]+\b""").replace(s) { match ->
            val token = match.value
            if (token.any { it.isDigit() }) {
                token.replace('O', '0').replace('o', '0')
            } else {
                token
            }
        }
        return s
    }

    internal fun extractNumbersFromLine(line: String): List<Double> {
        val normalized = normalizeNumericLine(line)
        return CURRENCY_NUMBER_REGEX.findAll(normalized)
            .mapNotNull { match ->
                val raw = match.groupValues[1].replace(",", "")
                // Skip overly long IDs/phone numbers
                val digitsOnly = raw.substringBefore('.')
                if (digitsOnly.length >= 8) null else raw.toDoubleOrNull()
            }
            .toList()
    }

    private fun normalizeLines(lines: List<String>): List<String> = lines
        .flatMap { it.split('\n') }
        .map { it.trim() }
        .filter { it.isNotBlank() }

    private fun containsAny(text: String, keywords: List<String>): Boolean =
        keywords.any { text.contains(it, ignoreCase = true) }

    private fun round2(value: Double): Double =
        kotlin.math.round(value * 100.0) / 100.0
}
