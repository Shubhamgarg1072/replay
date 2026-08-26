package com.replay.data.vault

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.replay.core.common.DispatcherProvider
import com.replay.domain.port.CredentialVault
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Named secrets, kept out of the database and out of every export.
 *
 * A [com.replay.domain.model.Action.SensitiveInput] step stores only an entry name; the value is
 * resolved here at run time. That indirection is what lets a case be committed to git or sent over
 * Slack — the recipient supplies their own values for the same names.
 *
 * **This stores values in plaintext preferences and is not yet the Keystore-backed implementation
 * REPLAY.md describes.** It is behind the [CredentialVault] port precisely so that becomes a change
 * to this file alone, and the file is excluded from backup and cloud extraction in the meantime.
 * Anything stronger has to wait for the M2 vault UI, because there is currently no screen on which a
 * user can enter a value at all.
 */
@Singleton
class DataStoreCredentialVault @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : CredentialVault {

    private val store = PreferenceDataStoreFactory.create(
        scope = kotlinx.coroutines.CoroutineScope(dispatchers.io + kotlinx.coroutines.SupervisorJob()),
        produceFile = { context.preferencesDataStoreFile(FILE_NAME) },
    )

    override fun observeEntryNames(): Flow<List<String>> =
        store.data.map { prefs -> prefs.asMap().keys.map { it.name }.sorted() }

    override suspend fun resolve(name: String): String? = withContext(dispatchers.io) {
        store.data.first()[stringPreferencesKey(name)]
    }

    override suspend fun put(name: String, value: String) {
        store.edit { it[stringPreferencesKey(name)] = value }
    }

    override suspend fun rename(from: String, to: String) {
        store.edit { prefs ->
            val value = prefs[stringPreferencesKey(from)] ?: return@edit
            prefs.remove(stringPreferencesKey(from))
            prefs[stringPreferencesKey(to)] = value
        }
    }

    override suspend fun delete(name: String) {
        store.edit { it.remove(stringPreferencesKey(name)) }
    }

    private companion object {
        /** Matches the exclusion in `data_extraction_rules.xml`; renaming one without the other leaks. */
        const val FILE_NAME = "replay_vault"
    }
}
