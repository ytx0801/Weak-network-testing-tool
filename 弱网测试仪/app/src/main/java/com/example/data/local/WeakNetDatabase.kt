package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [NetworkProfileEntity::class, ProbeHistoryEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class WeakNetDatabase : RoomDatabase() {
    abstract fun weakNetDao(): WeakNetDao

    companion object {
        @Volatile
        private var instance: WeakNetDatabase? = null

        fun getInstance(context: Context): WeakNetDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    WeakNetDatabase::class.java,
                    "weaknet_lab.db",
                ).build().also { instance = it }
            }
        }
    }
}
