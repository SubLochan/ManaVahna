package com.manavahana

import com.manavahana.ocr.RecordImageParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class RecordImageParsersTest {

    @Test
    fun parseFuelReceipt_extractsLabeledStationAmountLitersRateOdometerAndDate() {
        val lines = listOf(
            "INDIAN OIL CORPORATION LTD",
            "SRI VENKATESWARA FILLING STATION",
            "GSTIN: 36ABCDE1234F1Z5",
            "Receipt No: 98123456",
            "Date: 14/03/2026  Time: 09:42",
            "Product: XP95 Petrol",
            "Rate/Ltr : Rs 108.45",
            "Qty : 12.50 Ltrs",
            "Total Amount : ₹ 1,355.63",
            "Odometer : 24560 km"
        )

        val result = RecordImageParsers.parseFuelReceiptOrMeter(lines)

        assertEquals("Indian Oil", result.fuelStationName)
        assertEquals(108.45, result.pricePerLiter ?: 0.0, 0.01)
        assertEquals(12.50, result.litersFilled ?: 0.0, 0.01)
        assertEquals(1355.63, result.totalAmount ?: 0.0, 0.01)
        assertEquals(24560.0, result.odometerReading ?: 0.0, 0.01)
        assertNotNull(result.fuelDateMillis)

        val cal = Calendar.getInstance().apply { timeInMillis = result.fuelDateMillis!! }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.MARCH, cal.get(Calendar.MONTH))
        assertEquals(14, cal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun parseFuelPumpMeter_reconcilesUnlabeledAmountVolumeRateTriple() {
        val lines = listOf(
            "1500.00",
            "13.95",
            "107.53"
        )

        val result = RecordImageParsers.parseFuelReceiptOrMeter(lines)

        assertEquals(1500.0, result.totalAmount ?: 0.0, 0.01)
        assertEquals(13.95, result.litersFilled ?: 0.0, 0.01)
        assertEquals(107.53, result.pricePerLiter ?: 0.0, 0.01)
    }

    @Test
    fun parseFuelReceipt_crossCalculatesMissingLitersFromAmountAndRate() {
        val lines = listOf(
            "BHARAT PETROLEUM",
            "Rate: 100.00 /L",
            "Net Amt: Rs 500.00"
        )

        val result = RecordImageParsers.parseFuelReceiptOrMeter(lines)

        assertEquals("Bharat Petroleum", result.fuelStationName)
        assertEquals(500.0, result.totalAmount ?: 0.0, 0.01)
        assertEquals(100.0, result.pricePerLiter ?: 0.0, 0.01)
        assertEquals(5.0, result.litersFilled ?: 0.0, 0.01)
    }

    @Test
    fun parseServiceBill_extractsCenterTotalOdometerTypeDatesAndNotes() {
        val lines = listOf(
            "TAX INVOICE",
            "SRI SAI HYUNDAI SERVICE CENTER",
            "Date: 05-04-2026",
            "Odometer: 38240 KMS",
            "1. Castrol Engine Oil 5W30   1450.00",
            "2. Oil Filter Replacement     320.00",
            "3. Labour Charges             650.00",
            "SubTotal: 2420.00",
            "GST 18%: 435.60",
            "Grand Total: ₹ 2,855.60",
            "Next Service Due: 05-10-2026"
        )

        val result = RecordImageParsers.parseServiceBill(lines)

        assertEquals("SRI SAI HYUNDAI SERVICE CENTER", result.serviceCenter)
        assertEquals(2855.60, result.cost ?: 0.0, 0.01)
        assertEquals(38240.0, result.odometerReading ?: 0.0, 0.01)
        assertEquals("Engine Oil", result.serviceType)
        assertNotNull(result.serviceDateMillis)
        assertNotNull(result.nextServiceDateMillis)
        assertTrue(!result.notes.isNullOrBlank())
    }

    @Test
    fun parseExpenseReceipt_classifiesTollParkingAndWashingReceipts() {
        val tollResult = RecordImageParsers.parseExpenseReceipt(
            listOf(
                "NHAI TOLL PLAZA",
                "FASTag Lane 4",
                "19 Apr 2026",
                "Toll Fare Paid: Rs 145.00"
            )
        )
        assertEquals("Toll", tollResult.category)
        assertEquals(145.0, tollResult.amount ?: 0.0, 0.01)
        assertNotNull(tollResult.expenseDateMillis)

        val parkingResult = RecordImageParsers.parseExpenseReceipt(
            listOf(
                "CITY MALL PARKING LOT",
                "Date: 2026-04-21",
                "Total Fee: ₹ 80"
            )
        )
        assertEquals("Parking", parkingResult.category)
        assertEquals(80.0, parkingResult.amount ?: 0.0, 0.01)

        val washResult = RecordImageParsers.parseExpenseReceipt(
            listOf(
                "SPARKLE CAR FOAM WASH",
                "Amount Paid: 450.00"
            )
        )
        assertEquals("Washing", washResult.category)
        assertEquals(450.0, washResult.amount ?: 0.0, 0.01)
    }

    @Test
    fun parseVehicleInfo_extractsRcDetailsPlatesAndExpiryDates() {
        val rcLines = listOf(
            "GOVERNMENT OF TELANGANA",
            "CERTIFICATE OF REGISTRATION",
            "Regn No: TS 09 EX 4589",
            "Regn Date: 12-08-2022",
            "Maker: Hyundai Motor India",
            "Model: Creta SX",
            "Vehicle Class: LMV Motor Car",
            "Fuel Used: Diesel",
            "Insurance Upto: 11-08-2027",
            "PUCC Valid Upto: 10-02-2027"
        )

        val result = RecordImageParsers.parseVehicleInfo(rcLines)

        assertEquals("TS09EX4589", result.vehicleNumber)
        assertEquals("Hyundai", result.brand)
        assertEquals("Creta", result.model)
        assertEquals("Car", result.vehicleType)
        assertEquals("Diesel", result.fuelType)
        assertNotNull(result.purchaseDateMillis)
        assertNotNull(result.insuranceExpiryMillis)
        assertNotNull(result.pollutionExpiryMillis)
    }

    @Test
    fun parseVehicleInfo_handlesBhSeriesOcrLookalikesAndTwoWheeler() {
        val bhLines = listOf(
            "IND",
            "24 BH 1234 AB",
            "Royal Enfield Classic 350",
            "Petrol"
        )
        val bhResult = RecordImageParsers.parseVehicleInfo(bhLines)
        assertEquals("24BH1234AB", bhResult.vehicleNumber)
        assertEquals("Royal Enfield", bhResult.brand)
        assertEquals("Classic 350", bhResult.model)
        assertEquals("Bike", bhResult.vehicleType)
        assertEquals("Petrol", bhResult.fuelType)

        val fuzzyPlate = RecordImageParsers.extractIndianRegistrationNumber(
            listOf("IND", "TS O9 EX", "4589")
        )
        assertEquals("TS09EX4589", fuzzyPlate)
    }

    @Test
    fun parseVehicleInfo_extractsPucValidUptoWithoutMisassigningToInsurance() {
        val pucLines = listOf(
            "GOVERNMENT OF TELANGANA TRANSPORT DEPARTMENT",
            "FORM 59",
            "POLLUTION UNDER CONTROL CERTIFICATE",
            "Certificate Sl. No. : TS009PUC445512",
            "Regn No : TS 09 EX 4589",
            "Date of Test : 29/11/2025   Valid Upto : 28/05/2026",
            "Fuel : Petrol"
        )

        val result = RecordImageParsers.parseVehicleInfo(pucLines)

        assertEquals("TS09EX4589", result.vehicleNumber)
        assertNull("PUC Valid Upto must not populate insuranceExpiryMillis", result.insuranceExpiryMillis)
        assertNotNull(result.pollutionExpiryMillis)
        val cal = Calendar.getInstance().apply { timeInMillis = result.pollutionExpiryMillis!! }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.MAY, cal.get(Calendar.MONTH))
        assertEquals(28, cal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun parseDocumentInfo_extractsPucExpiryAcrossMultilineSlashMonthAndGarbledLayouts() {
        val stackedPuc = listOf(
            "EMISSION TEST CERTIFICATE",
            "PUCC No: MH12PUC998877",
            "Test Date",
            "15/02/2026",
            "Validity Upto",
            "14/Aug/2026",
            "Fee Paid: Rs 100"
        )

        val stackedResult = RecordImageParsers.parseDocumentInfo(stackedPuc)
        assertEquals("Pollution Certificate", stackedResult.docType)
        assertEquals("MH12PUC998877", stackedResult.certificateNumber)
        assertEquals(100.0, stackedResult.feeAmount ?: 0.0, 0.01)
        assertNotNull(stackedResult.expiryDateMillis)
        val cal = Calendar.getInstance().apply { timeInMillis = stackedResult.expiryDateMillis!! }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.AUGUST, cal.get(Calendar.MONTH))
        assertEquals(14, cal.get(Calendar.DAY_OF_MONTH))

        val garbledLabelPuc = listOf(
            "POLLUTION UNDER CONTROL",
            "Test Date : 01 - 03 - 2026",
            "Va1id Upt0",
            "31-O8-2O26"
        )
        val garbledResult = RecordImageParsers.parseDocumentInfo(garbledLabelPuc, hintDocType = "Pollution Certificate")
        assertNotNull(garbledResult.expiryDateMillis)
        val gCal = Calendar.getInstance().apply { timeInMillis = garbledResult.expiryDateMillis!! }
        assertEquals(2026, gCal.get(Calendar.YEAR))
        assertEquals(Calendar.AUGUST, gCal.get(Calendar.MONTH))
        assertEquals(31, gCal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun parseFuelReceipt_handlesAllInOneLineHpclOcrQuirksAndTabularColumns() {
        val hpclSingleLine = listOf(
            "H.P.C.L. AUTO CARE",
            "Date: 29/11/2026  Time: 18:20",
            "Nozzle: 02  Rate: 109.42  Vol: 4.57  Amt: 500.00"
        )
        val hpResult = RecordImageParsers.parseFuelReceiptOrMeter(hpclSingleLine)
        assertEquals("HP", hpResult.fuelStationName)
        assertEquals(109.42, hpResult.pricePerLiter ?: 0.0, 0.01)
        assertEquals(4.57, hpResult.litersFilled ?: 0.0, 0.01)
        assertEquals(500.0, hpResult.totalAmount ?: 0.0, 0.01)
        assertNotNull(hpResult.fuelDateMillis)

        val tabularQuirky = listOf(
            "B.P.C.L. HIGHWAY FUELS",
            "RATE   QTY   AMOUNT",
            "107 . 48   9,30   10OO.00"
        )
        val bpResult = RecordImageParsers.parseFuelReceiptOrMeter(tabularQuirky)
        assertEquals("Bharat Petroleum", bpResult.fuelStationName)
        assertEquals(107.48, bpResult.pricePerLiter ?: 0.0, 0.01)
        assertEquals(9.30, bpResult.litersFilled ?: 0.0, 0.01)
        assertEquals(1000.0, bpResult.totalAmount ?: 0.0, 0.01)
    }

    @Test
    fun parseAllParsers_handleEmptyOrNoiseGracefully() {
        val noise = listOf("   ", "---", "###")
        assertEquals(0, RecordImageParsers.parseFuelReceiptOrMeter(noise).detectedFieldCount())
        assertEquals(0, RecordImageParsers.parseServiceBill(noise).detectedFieldCount())
        assertEquals(0, RecordImageParsers.parseExpenseReceipt(emptyList()).detectedFieldCount())
        assertEquals(0, RecordImageParsers.parseDocumentInfo(noise).detectedFieldCount())
        val emptyVehicle = RecordImageParsers.parseVehicleInfo(noise)
        assertEquals(0, emptyVehicle.detectedFieldCount())
        assertNull(emptyVehicle.vehicleNumber)
    }
}
