package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WeakNetDao {
    @Query("SELECT * FROM network_profiles ORDER BY isBuiltIn DESC, createdAtMillis ASC")
    fun observeAllProfiles(): Flow<List<NetworkProfileEntity>>

    @Query("SELECT COUNT(*) FROM network_profiles")
    suspend fun getProfileCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: NetworkProfileEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfiles(profiles: List<NetworkProfileEntity>)

    @Update
    suspend fun updateProfile(profile: NetworkProfileEntity)

    @Query("DELETE FROM network_profiles WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustomProfile(id: Long)

    @Query("SELECT * FROM probe_history ORDER BY timestampMillis DESC LIMIT 50")
    fun observeProbeHistory(): Flow<List<ProbeHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProbeHistory(entry: ProbeHistoryEntity)

    @Query("DELETE FROM probe_history")
    suspend fun clearProbeHistory()
}
