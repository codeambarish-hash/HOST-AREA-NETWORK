package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlaceCategory
import com.example.data.local.SignalPlace
import com.example.data.local.room.HanDatabase
import com.example.data.local.room.SavedSignalPlaceEntity
import com.example.data.local.room.SavedSignalPlaceRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HanSavedSignalPlacesRoomTest {

    private lateinit var context: Context
    private lateinit var db: HanDatabase
    private lateinit var repository: SavedSignalPlaceRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, HanDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = SavedSignalPlaceRepository(db.savedSignalPlaceDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun daoCrudAndReactiveQueries_workEndToEnd() = runBlocking {
        val dao = db.savedSignalPlaceDao()
        val now = 1_735_000_000_000L

        val home = SavedSignalPlaceEntity(
            id = "place-home",
            name = "Living Room",
            building = "Main House",
            floor = "1st",
            category = PlaceCategory.HOME.name,
            description = null,
            notes = "Near router",
            latitude = 37.774929,
            longitude = -122.419416,
            locationLabel = "San Francisco, CA",
            signalRating = 5,
            signalQualityLabel = "Excellent",
            lastWifiRssiDbm = -48,
            lastCellularDbm = null,
            lastDownloadMbps = 180.5,
            lastTransport = "Wi-Fi",
            createdAtMillis = now,
            updatedAtMillis = now
        )
        val office = home.copy(
            id = "place-office",
            name = "Conference Room B",
            category = PlaceCategory.OFFICE.name,
            latitude = 37.7897,
            longitude = -122.4014,
            locationLabel = "HQ Floor 4",
            signalRating = 2,
            signalQualityLabel = "Weak",
            updatedAtMillis = now + 1_000L
        )

        dao.insert(home)
        dao.insert(office)

        val all = dao.observeAll().first()
        assertEquals(2, all.size)
        // Ordered by updatedAtMillis DESC
        assertEquals("place-office", all.first().id)

        val homeOnly = dao.observeByCategory(PlaceCategory.HOME.name).first()
        assertEquals(1, homeOnly.size)
        assertEquals("place-home", homeOnly.first().id)

        val goodPlus = dao.observeByMinRating(4).first()
        assertEquals(1, goodPlus.size)
        assertEquals("place-home", goodPlus.first().id)

        dao.updateRating("place-office", 4, "Good", now + 2_000L)
        assertEquals(2, dao.observeByMinRating(4).first().size)
        assertEquals(4, dao.getById("place-office")?.signalRating)

        dao.updateSignalSnapshot(
            id = "place-office",
            signalRating = 5,
            signalQualityLabel = "Excellent",
            wifiRssiDbm = -52,
            cellularDbm = -88,
            downloadMbps = 125.0,
            transport = "Wi-Fi",
            updatedAtMillis = now + 3_000L
        )
        val updated = dao.getById("place-office")
        assertNotNull(updated)
        assertEquals(-52, updated?.lastWifiRssiDbm)
        assertEquals(-88, updated?.lastCellularDbm)
        assertEquals(125.0, updated?.lastDownloadMbps ?: 0.0, 0.01)

        dao.deleteById("place-home")
        assertEquals(1, dao.count())

        dao.deleteAll()
        assertEquals(0, dao.count())
    }

    @Test
    fun migrateFromJsonIfNeeded_isIdempotentAndPreservesRoomEdits() = runBlocking {
        val legacyPlace = SignalPlace(
            id = "legacy-1",
            name = "Library Desk",
            building = "North Hall",
            floor = "2",
            category = PlaceCategory.COLLEGE,
            latitude = 40.7128,
            longitude = -74.0060,
            locationLabel = "Reading Wing",
            signalRating = 3,
            signalQualityLabel = "Fair"
        )

        repository.migrateFromJsonIfNeeded(listOf(legacyPlace))
        assertEquals(1, repository.count())

        // User upgrades rating inside Room
        repository.updateRating("legacy-1", 5)
        assertEquals(5, repository.getById("legacy-1")?.signalRating)
        assertEquals("Excellent", repository.getById("legacy-1")?.signalQualityLabel)

        // Re-running legacy migration must NOT overwrite the user's Room update
        repository.migrateFromJsonIfNeeded(listOf(legacyPlace))
        val afterSecondMigration = repository.getById("legacy-1")
        assertEquals(5, afterSecondMigration?.signalRating)
        assertEquals("Excellent", afterSecondMigration?.signalQualityLabel)
        assertEquals(40.7128, afterSecondMigration?.latitude ?: 0.0, 0.0001)
        assertEquals(-74.0060, afterSecondMigration?.longitude ?: 0.0, 0.0001)
    }

    @Test
    fun updateFromMeasurement_populatesUnratedAndPreservesExplicitRating() = runBlocking {
        val unrated = SignalPlace(
            id = "p-unrated",
            name = "Park Bench",
            category = PlaceCategory.PUBLIC_PLACE,
            signalRating = null
        )
        val rated = SignalPlace(
            id = "p-rated",
            name = "Studio",
            category = PlaceCategory.OFFICE,
            signalRating = 2,
            signalQualityLabel = "Weak"
        )
        repository.savePlace(unrated)
        repository.savePlace(rated)

        // Unrated place automatically receives real-measurement derived rating
        repository.updateFromMeasurement(
            placeId = "p-unrated",
            wifiRssiDbm = -50,
            cellularDbm = null,
            cellularMetricLabel = null,
            downloadMbps = 120.0,
            transportLabel = "Wi-Fi",
            overwriteUserRating = false
        )
        val nowUnrated = repository.getById("p-unrated")
        assertNotNull(nowUnrated?.signalRating)
        assertTrue((nowUnrated?.signalRating ?: 0) >= 4)

        // Explicitly rated place keeps user rating unless overwriteUserRating=true
        repository.updateFromMeasurement(
            placeId = "p-rated",
            wifiRssiDbm = -45,
            cellularDbm = null,
            cellularMetricLabel = null,
            downloadMbps = 200.0,
            transportLabel = "Wi-Fi",
            overwriteUserRating = false
        )
        assertEquals(2, repository.getById("p-rated")?.signalRating)

        repository.updateFromMeasurement(
            placeId = "p-rated",
            wifiRssiDbm = -45,
            cellularDbm = null,
            cellularMetricLabel = null,
            downloadMbps = 200.0,
            transportLabel = "Wi-Fi",
            overwriteUserRating = true
        )
        assertEquals(5, repository.getById("p-rated")?.signalRating)
        assertEquals("Excellent", repository.getById("p-rated")?.signalQualityLabel)
    }

    @Test
    fun deriveSignalRating_handlesWifiCellularSpeedAndMissingData() {
        val (missingRating, missingLabel) = SavedSignalPlaceRepository.deriveSignalRating(
            wifiRssiDbm = null,
            cellularDbm = null,
            cellularMetricLabel = null,
            downloadMbps = null
        )
        assertNull(missingRating)
        assertEquals("Unrated", missingLabel)

        val (excellentWifi, excellentLabel) = SavedSignalPlaceRepository.deriveSignalRating(
            wifiRssiDbm = -45
        )
        assertEquals(5, excellentWifi)
        assertEquals("Excellent", excellentLabel)

        val (poorCell, poorLabel) = SavedSignalPlaceRepository.deriveSignalRating(
            wifiRssiDbm = null,
            cellularDbm = -125,
            cellularMetricLabel = "LTE RSRP"
        )
        assertEquals(1, poorCell)
        assertEquals("Poor", poorLabel)

        val (goodSpeed, _) = SavedSignalPlaceRepository.deriveSignalRating(
            wifiRssiDbm = null,
            downloadMbps = 55.0
        )
        assertNotNull(goodSpeed)
        assertTrue((goodSpeed ?: 0) >= 4)
    }

    @Test
    fun validateCoordinates_rejectsOutOfRangeAndNonFiniteValues() {
        assertEquals(37.7749, SavedSignalPlaceRepository.validateLatitude(37.7749)!!, 0.0001)
        assertEquals(-90.0, SavedSignalPlaceRepository.validateLatitude(-90.0)!!, 0.0001)
        assertEquals(90.0, SavedSignalPlaceRepository.validateLatitude(90.0)!!, 0.0001)
        assertNull(SavedSignalPlaceRepository.validateLatitude(90.1))
        assertNull(SavedSignalPlaceRepository.validateLatitude(-90.1))
        assertNull(SavedSignalPlaceRepository.validateLatitude(Double.NaN))
        assertNull(SavedSignalPlaceRepository.validateLatitude(Double.POSITIVE_INFINITY))

        assertEquals(-122.4194, SavedSignalPlaceRepository.validateLongitude(-122.4194)!!, 0.0001)
        assertEquals(-180.0, SavedSignalPlaceRepository.validateLongitude(-180.0)!!, 0.0001)
        assertEquals(180.0, SavedSignalPlaceRepository.validateLongitude(180.0)!!, 0.0001)
        assertNull(SavedSignalPlaceRepository.validateLongitude(180.01))
        assertNull(SavedSignalPlaceRepository.validateLongitude(-180.01))
        assertNull(SavedSignalPlaceRepository.validateLongitude(Double.NaN))
        assertNull(SavedSignalPlaceRepository.validateLongitude(Double.NEGATIVE_INFINITY))
    }

    @Test
    fun savePlace_stripsInvalidCoordinatesAndNormalizesOutOfRangeRating() = runBlocking {
        val saved = repository.savePlace(
            SignalPlace(
                id = "invalid-geo",
                name = "  Rooftop  ",
                category = PlaceCategory.PUBLIC_PLACE,
                latitude = 123.0,
                longitude = -200.0,
                locationLabel = "   ",
                signalRating = 99
            )
        )
        assertNull(saved.latitude)
        assertNull(saved.longitude)
        assertNull(saved.locationLabel)
        assertNull(saved.signalRating)
        assertEquals("Unrated", saved.signalQualityLabel)

        val fetched = repository.getById("invalid-geo")
        assertNotNull(fetched)
        assertNull(fetched?.latitude)
        assertNull(fetched?.longitude)
        assertNull(fetched?.signalRating)
    }

    @Test
    fun migration_10_11_createsSavedSignalPlacesTableAndPreservesExistingV10Table() {
        val dbFile = context.getDatabasePath("test_mig_10_11.db")
        if (dbFile.exists()) dbFile.delete()

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.name)
            .callback(object : SupportSQLiteOpenHelper.Callback(10) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS network_health_reports (
                            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            timestamp INTEGER NOT NULL,
                            networkType TEXT NOT NULL,
                            healthScore INTEGER NOT NULL,
                            statusLabel TEXT NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        "INSERT INTO network_health_reports (timestamp, networkType, healthScore, statusLabel) VALUES (1735000000000, 'Wi-Fi', 92, 'Excellent')"
                    )
                }

                override fun onUpgrade(
                    db: androidx.sqlite.db.SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int
                ) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val supportDb = helper.writableDatabase
        try {
            HanDatabase.MIGRATION_10_11.migrate(supportDb)

            // Existing v10 row is preserved
            supportDb.query("SELECT healthScore, statusLabel FROM network_health_reports").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(92, cursor.getInt(0))
                assertEquals("Excellent", cursor.getString(1))
            }

            // New saved_signal_places table accepts inserts and has expected columns
            supportDb.execSQL(
                """
                INSERT INTO saved_signal_places (
                    id, name, category, latitude, longitude, locationLabel,
                    signalRating, signalQualityLabel, createdAtMillis, updatedAtMillis
                ) VALUES (
                    'mig-place', 'Campus Lawn', 'OUTDOOR', 37.4275, -122.1697, 'Quad',
                    4, 'Good', 1735000000000, 1735000000000
                )
                """.trimIndent()
            )
            supportDb.query("SELECT name, latitude, longitude, signalRating, signalQualityLabel FROM saved_signal_places WHERE id = 'mig-place'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Campus Lawn", cursor.getString(0))
                assertEquals(37.4275, cursor.getDouble(1), 0.0001)
                assertEquals(-122.1697, cursor.getDouble(2), 0.0001)
                assertEquals(4, cursor.getInt(3))
                assertEquals("Good", cursor.getString(4))
            }

            // Verify all 3 indexes exist
            val indexNames = mutableSetOf<String>()
            supportDb.query("PRAGMA index_list('saved_signal_places')").use { cursor ->
                while (cursor.moveToNext()) {
                    indexNames.add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
                }
            }
            assertTrue(indexNames.contains("index_saved_signal_places_category"))
            assertTrue(indexNames.contains("index_saved_signal_places_signalRating"))
            assertTrue(indexNames.contains("index_saved_signal_places_updatedAtMillis"))
        } finally {
            supportDb.close()
            helper.close()
            SQLiteDatabase.deleteDatabase(dbFile)
        }
    }
}
