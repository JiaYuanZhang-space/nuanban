package com.nuanban.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.dataStore by preferencesDataStore(name = "nuanban_creds")

class DataStoreCredentialStore(private val context: Context) : CredentialStore {
    private val K_ID = stringPreferencesKey("deviceId")
    private val K_TOKEN = stringPreferencesKey("token")
    private val K_NAME = stringPreferencesKey("name")
    private val K_MODE = stringPreferencesKey("mode")

    override suspend fun load(): Credentials? {
        val p = context.dataStore.data.first()
        val id = p[K_ID] ?: return null
        return Credentials(id, p[K_TOKEN] ?: return null, p[K_NAME] ?: "")
    }

    override suspend fun save(c: Credentials) {
        context.dataStore.edit {
            it[K_ID] = c.deviceId; it[K_TOKEN] = c.token; it[K_NAME] = c.name
        }
    }

    override suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }

    override suspend fun loadMode(): String? = context.dataStore.data.first()[K_MODE]

    override suspend fun saveMode(mode: String?) {
        context.dataStore.edit {
            if (mode == null) it.remove(K_MODE) else it[K_MODE] = mode
        }
    }
}
