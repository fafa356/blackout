package ua.outage.volyn.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.datetime.Instant
import ua.outage.volyn.data.local.dao.AddressDao
import ua.outage.volyn.data.local.mappers.toDomain
import ua.outage.volyn.data.local.mappers.toEntity
import ua.outage.volyn.domain.model.AddressProfile
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.repository.SettingsRepository

private val Context.outageSettings: DataStore<Preferences> by preferencesDataStore("outage_settings")

class SettingsRepositoryImpl(
    private val context: Context,
    private val addressDao: AddressDao,
) : SettingsRepository {
    private object Keys {
        val QUEUE_ID = stringPreferencesKey("selected_queue_id")
        val OFFSET = intPreferencesKey("notify_offset_minutes")
        val NOTIFICATIONS = booleanPreferencesKey("notifications_enabled")
        val ALARM_IDS = stringSetPreferencesKey("scheduled_alarm_ids")
        val ACTIVE_ADDRESS_ID = stringPreferencesKey("active_address_id")
        val LAST_FORM_FETCH = longPreferencesKey("last_form_fetch_at")
    }

    override fun observeSelectedQueueId(): Flow<String?> = context.outageSettings.data
        .map { it[Keys.QUEUE_ID] }

    override suspend fun selectedQueueId(): String? =
        context.outageSettings.data.map { it[Keys.QUEUE_ID] }.first()

    override suspend fun setSelectedQueue(queue: Queue) {
        context.outageSettings.edit { it[Keys.QUEUE_ID] = queue.id }
    }

    override suspend fun clearSelectedQueue() {
        context.outageSettings.edit { it.remove(Keys.QUEUE_ID) }
    }

    override fun observeNotificationsEnabled(): Flow<Boolean> = context.outageSettings.data
        .map { it[Keys.NOTIFICATIONS] ?: true }

    override suspend fun notificationsEnabled(): Boolean =
        context.outageSettings.data.map { it[Keys.NOTIFICATIONS] ?: true }.first()

    override suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.outageSettings.edit { it[Keys.NOTIFICATIONS] = enabled }
    }

    override suspend fun notifyOffsetMinutes(): Int =
        context.outageSettings.data.map { it[Keys.OFFSET] ?: 30 }.first()

    override suspend fun scheduledAlarmIds(): Set<String> =
        context.outageSettings.data.map { it[Keys.ALARM_IDS] ?: emptySet() }.first()

    override suspend fun setScheduledAlarmIds(ids: Set<String>) {
        context.outageSettings.edit { it[Keys.ALARM_IDS] = ids }
    }

    override fun observeAddresses(): Flow<List<AddressProfile>> =
        addressDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeActiveAddress(): Flow<AddressProfile?> =
        combine(addressDao.observeAll(), context.outageSettings.data) { list, prefs ->
            val id = prefs[Keys.ACTIVE_ADDRESS_ID]
            list.firstOrNull { it.id == id }?.toDomain() ?: list.firstOrNull()?.toDomain()
        }

    override suspend fun activeAddress(): AddressProfile? {
        val id = context.outageSettings.data.map { it[Keys.ACTIVE_ADDRESS_ID] }.first()
        return addressDao.get(id.orEmpty())?.toDomain() ?: addressDao.first()?.toDomain()
    }

    override suspend fun saveAddress(profile: AddressProfile) {
        val order = addressDao.get(profile.id)?.sortOrder ?: (addressDao.maxOrder() + 1)
        addressDao.upsert(profile.toEntity(order))
        context.outageSettings.edit { it[Keys.ACTIVE_ADDRESS_ID] = profile.id }
    }

    override suspend fun setActiveAddress(id: String) {
        context.outageSettings.edit { it[Keys.ACTIVE_ADDRESS_ID] = id }
    }

    override suspend fun renameAddress(id: String, label: String) {
        addressDao.rename(id, label)
    }

    override suspend fun deleteAddress(id: String) {
        addressDao.delete(id)
        val current = context.outageSettings.data.map { it[Keys.ACTIVE_ADDRESS_ID] }.first()
        if (current == id) {
            val next = addressDao.first()?.id
            context.outageSettings.edit { prefs ->
                if (next == null) prefs.remove(Keys.ACTIVE_ADDRESS_ID)
                else prefs[Keys.ACTIVE_ADDRESS_ID] = next
            }
        }
    }

    override suspend fun lastFormFetchAt(): Instant? = context.outageSettings.data
        .map { it[Keys.LAST_FORM_FETCH] }.first()?.let { Instant.fromEpochMilliseconds(it) }

    override suspend fun setFormFetch(fetchedAt: Instant) {
        context.outageSettings.edit { prefs ->
            prefs[Keys.LAST_FORM_FETCH] = fetchedAt.toEpochMilliseconds()
        }
    }
}
