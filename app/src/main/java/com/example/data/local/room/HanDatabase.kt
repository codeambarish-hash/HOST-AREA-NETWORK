package com.example.data.local.room

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SignalDiagnosticEntity::class,
        SpeedTestEntity::class,
        NetworkEventEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class HanDatabase : RoomDatabase() {
    abstract fun signalDiagnosticDao(): SignalDiagnosticDao
    abstract fun speedTestDao(): SpeedTestDao
    abstract fun networkEventDao(): NetworkEventDao

    companion object {
        private const val DATABASE_NAME = "han_local_diagnostics.db"

        @Volatile
        private var INSTANCE: HanDatabase? = null

        fun getInstance(context: Context): HanDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HanDatabase::class.java,
                    DATABASE_NAME
                ).build().also { INSTANCE = it }
            }
        }
    }
}
