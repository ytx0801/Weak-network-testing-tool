package com.example.data

import com.example.data.local.BuiltInPresets
import com.example.data.local.NetworkProfileEntity
import com.example.data.local.ProbeHistoryEntity
import com.example.data.local.WeakNetDao
import com.example.data.preferences.EnginePreferencesRepository
import com.example.data.preferences.EngineSettings
import kotlinx.coroutines.flow.Flow

class WeakNetRepository(
    private val dao: WeakNetDao,
    private val preferences: EnginePreferencesRepository,
) {
    val profiles: Flow<List<NetworkProfileEntity>> = dao.observeAllProfiles()
    val probeHistory: Flow<List<ProbeHistoryEntity>> = dao.observeProbeHistory()
    val engineSettings: Flow<EngineSettings> = preferences.settingsFlow

    suspend fun ensureBuiltInPresetsSeeded() {
        if (dao.getProfileCount() == 0) {
            dao.insertProfiles(BuiltInPresets.defaults())
        }
    }

    suspend fun saveCustomProfile(profile: NetworkProfileEntity): Long {
        return dao.insertProfile(profile.copy(isBuiltIn = false))
    }

    suspend fun updateCustomProfile(profile: NetworkProfileEntity) {
        if (!profile.isBuiltIn) {
            dao.updateProfile(profile)
        }
    }

    suspend fun deleteCustomProfile(id: Long) {
        dao.deleteCustomProfile(id)
    }

    suspend fun saveProbeHistory(entry: ProbeHistoryEntity) {
        dao.insertProbeHistory(entry)
    }

    suspend fun clearProbeHistory() {
        dao.clearProbeHistory()
    }

    suspend fun updateSelectedProfileId(id: Long) = preferences.updateSelectedProfileId(id)
    suspend fun updateMtu(mtu: Int) = preferences.updateMtu(mtu)
    suspend fun updateBlockIpv6(block: Boolean) = preferences.updateBlockIpv6(block)
    suspend fun updateAllowedPackages(packages: List<String>) = preferences.updateAllowedPackages(packages)
    suspend fun resetEngineSettings() = preferences.resetSettings()
}
