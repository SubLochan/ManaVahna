package com.manavahana

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.manavahana.data.database.AppDatabase
import com.manavahana.data.model.Document
import com.manavahana.data.model.Vehicle
import com.manavahana.data.preferences.UserPreferencesRepository
import com.manavahana.data.repository.ManaVahanaRepository
import com.manavahana.ui.ManaVahanaViewModel
import com.manavahana.worker.DocumentNotificationScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExpiryNotificationSyncTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: ManaVahanaRepository
    private lateinit var viewModel: ManaVahanaViewModel
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(Runnable::run)
            .setTransactionExecutor(Runnable::run)
            .build()
        repository = ManaVahanaRepository(
            db.vehicleDao(),
            db.serviceLogDao(),
            db.fuelLogDao(),
            db.expenseDao(),
            db.documentDao(),
            db.reminderDao(),
            db.userDao()
        )
        viewModel = ManaVahanaViewModel(repository, UserPreferencesRepository(context))
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun renewingInsuranceDocument_syncsVehicle_cleansStaleReminders_andCancelsTrayNotifications() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        val dayMs = 24 * 60 * 60 * 1000L
        val expiredDate = now - (3 * dayMs)
        val renewedDate = now + (365 * dayMs)

        // 1. Add a vehicle with expired Insurance & Pollution dates (creates auto renewal reminders)
        viewModel.addVehicle(
            Vehicle(
                vehicleName = "Swift",
                vehicleNumber = "AP01XY9999",
                brand = "Maruti",
                model = "VXi",
                vehicleType = "Car",
                fuelType = "Petrol",
                purchaseDate = now - (400 * dayMs),
                insuranceExpiry = expiredDate,
                pollutionExpiry = expiredDate
            )
        )
        advanceUntilIdle()

        val vehicle = repository.allVehicles.first().single()

        // 2. Add an expired Insurance document for the same vehicle
        viewModel.addDocument(
            context,
            Document(
                vehicleId = vehicle.id,
                docType = "Insurance",
                title = "Policy 2025",
                expiryDate = expiredDate,
                documentPath = "/files/p2025.pdf"
            )
        )
        advanceUntilIdle()

        val doc = repository.allDocuments.first().single()
        val initialReminders = repository.allReminders.first()
        val insReminder = initialReminders.first { it.category == "Insurance" }

        // Simulate active notifications currently sitting in the notification tray
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val dummyNotification = NotificationCompat.Builder(context, "manavahana_reminders")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Expired")
            .build()
        notificationManager.notify(DocumentNotificationScheduler.vehicleInsuranceNotificationId(vehicle.id), dummyNotification)
        notificationManager.notify(DocumentNotificationScheduler.documentNotificationId(doc.id), dummyNotification)
        notificationManager.notify(DocumentNotificationScheduler.reminderNotificationId(insReminder.id), dummyNotification)

        val shadowNm = Shadows.shadowOf(notificationManager)
        assertEquals(3, shadowNm.allNotifications.size)

        // 3. Renew document with a NEW title and future expiry date
        val renewedDoc = doc.copy(
            title = "Policy 2026",
            expiryDate = renewedDate,
            documentPath = "/files/p2026.pdf"
        )
        viewModel.updateDocument(context, renewedDoc)
        advanceUntilIdle()

        // Verify Vehicle.insuranceExpiry is now synced to renewedDate (pollution remains expiredDate)
        val updatedVehicle = repository.getVehicleById(vehicle.id).first()!!
        assertEquals(renewedDate, updatedVehicle.insuranceExpiry)
        assertEquals(expiredDate, updatedVehicle.pollutionExpiry)

        // Verify old Insurance reminders ("Swift - Insurance Renewal" and "Policy 2025 Expiry") were removed
        // and only the new "Policy 2026 Expiry" exists for Insurance; PUC reminder stays intact
        val remindersAfterRenew = repository.allReminders.first()
        val insuranceReminders = remindersAfterRenew.filter { it.category == "Insurance" }
        assertEquals(1, insuranceReminders.size)
        assertEquals("Policy 2026 Expiry", insuranceReminders.single().title)
        assertEquals(renewedDate, insuranceReminders.single().reminderDate)
        assertTrue(remindersAfterRenew.any { it.category == "Pollution" })

        // Verify active tray notifications for Vehicle Insurance, Document, and old Reminder were dismissed
        assertEquals(0, shadowNm.allNotifications.size)
    }

    @Test
    fun updatingVehicleExpiry_syncsMatchingDocumentAndReminders() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        val dayMs = 24 * 60 * 60 * 1000L
        val oldExpiredDate = now - (2 * dayMs)
        val newPucDate = now + (180 * dayMs)

        viewModel.addVehicle(
            Vehicle(
                vehicleName = "Activa",
                vehicleNumber = "TS08CD4321",
                brand = "Honda",
                model = "6G",
                vehicleType = "Bike",
                fuelType = "Petrol",
                purchaseDate = now - (300 * dayMs),
                insuranceExpiry = now + (200 * dayMs),
                pollutionExpiry = oldExpiredDate
            )
        )
        advanceUntilIdle()

        val vehicle = repository.allVehicles.first().single()
        viewModel.addDocument(
            context,
            Document(
                vehicleId = vehicle.id,
                docType = "Pollution Certificate",
                title = "PUC Cert",
                expiryDate = oldExpiredDate,
                documentPath = "/files/puc_old.pdf"
            )
        )
        advanceUntilIdle()

        // Edit vehicle directly to update PUC expiry
        viewModel.updateVehicle(vehicle.copy(pollutionExpiry = newPucDate))
        advanceUntilIdle()

        val updatedDoc = repository.allDocuments.first().single()
        assertEquals(newPucDate, updatedDoc.expiryDate)

        val pucReminders = repository.allReminders.first().filter { it.category == "Pollution" }
        assertEquals(1, pucReminders.size)
        assertTrue(pucReminders.single().reminderDate > now + (170 * dayMs))
    }
}
