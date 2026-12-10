package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "weaknet_settings")

data class EngineSettings(
    val mtu: Int = 1500,
    val blockIpv6: Boolean = true,
    val selectedProfileId: Long = 1L,
    val allowedPackages: List<String> = emptyList(),
)

class EnginePreferencesRepository(private val context: Context) {
    private object Keys {
        val MTU = intPreferencesKey("mtu")
        val BLOCK_IPV6 = booleanPreferencesKey("block_ipv6")
        val SELECTED_PROFILE_ID = longPreferencesKey("selected_profile_id")
        val ALLOWED_PACKAGES = stringPreferencesKey("allowed_packages")
    }

    val settingsFlow: Flow<EngineSettings> = context.dataStore.data.map { prefs ->
        val rawPackages = prefs[Keys.ALLOWED_PACKAGES].orEmpty()
        EngineSettings(
            mtu = prefs[Keys.MTU] ?: 1500,
            blockIpv6 = prefs[Keys.BLOCK_IPV6] ?: true,
            selectedProfileId = prefs[Keys.SELECTED_PROFILE_ID] ?: 1L,
            allowedPackages = if (rawPackages.isBlank()) {
                emptyList()
            } else {
                rawPackages.split(",").filter { it.isNotBlank() }
            },
        )
    }

    suspend fun updateMtu(mtu: Int) {
        context.dataStore.edit { it[Keys.MTU] = mtu.coerceIn(1200, 1500) }
    }

    suspend fun updateBlockIpv6(block: Boolean) {
        context.dataStore.edit { it[Keys.BLOCK_IPV6] = block }
    }

    suspend fun updateSelectedProfileId(profileId: Long) {
        context.dataStore.edit { it[Keys.SELECTED_PROFILE_ID] = profileId }
    }

    suspend fun updateAllowedPackages(packages: List<String>) {
        context.dataStore.edit {
            it[Keys.ALLOWED_PACKAGES] = packages.distinct().joinToString(",")
        }
    }

    suspend fun resetSettings() {
        context.dataStore.edit {
            it[Keys.MTU] = 1500
            it[Keys.BLOCK_IPV6] = true
            it[Keys.ALLOWED_PACKAGES] = ""
        }
    }
}
