package com.nuanban.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

// 儿女端给每个老人起的本地别名（peerId -> 别名）。仅本机，不上服务器。
interface AliasStore {
    suspend fun all(): Map<String, String>
    suspend fun set(peerId: String, alias: String)
    suspend fun remove(peerId: String)
}

private val Context.aliasDataStore by preferencesDataStore(name = "nuanban_alias")

class DataStoreAliasStore(private val context: Context) : AliasStore {
    override suspend fun all(): Map<String, String> {
        val prefs = context.aliasDataStore.data.first()
        return prefs.asMap().entries.associate { (k, v) -> k.name to v.toString() }
    }

    override suspend fun set(peerId: String, alias: String) {
        context.aliasDataStore.edit { it[stringPreferencesKey(peerId)] = alias }
    }

    override suspend fun remove(peerId: String) {
        context.aliasDataStore.edit { it.remove(stringPreferencesKey(peerId)) }
    }
}
