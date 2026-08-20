package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {
    @Query("SELECT * FROM devices ORDER BY name ASC")
    fun getAllDevices(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE id = :id LIMIT 1")
    suspend fun getDeviceById(id: String): DeviceEntity?

    @Query("SELECT * FROM devices WHERE id = :id LIMIT 1")
    fun observeDeviceById(id: String): Flow<DeviceEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(device: DeviceEntity)

    @Update
    suspend fun update(device: DeviceEntity)

    @Query("UPDATE devices SET isOnline = :isOnline, latencyMs = :latencyMs, lastSeen = :lastSeen WHERE id = :id")
    suspend fun updateStatus(id: String, isOnline: Boolean, latencyMs: Long, lastSeen: Long)

    @Query("UPDATE devices SET isOnline = :isOnline, latencyMs = :latencyMs, lastSeen = :lastSeen, lastKnownMetricsJson = :metricsJson WHERE id = :id")
    suspend fun updateMetricsAndStatus(id: String, isOnline: Boolean, latencyMs: Long, lastSeen: Long, metricsJson: String?)

    @Query("DELETE FROM devices WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM devices")
    suspend fun deleteAll()
}
