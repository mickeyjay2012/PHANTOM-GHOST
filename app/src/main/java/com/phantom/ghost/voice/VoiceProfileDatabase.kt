package com.phantom.ghost.voice

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

@Entity(tableName = "voice_profiles")
data class VoiceProfileEntity(
    @PrimaryKey val localProfileId: String,
    val embedding: ByteArray,
    val dimensions: Int,
    val modelVersion: String,
    val updatedAtMillis: Long
)

@Dao
interface VoiceProfileDao {
    @Query("SELECT * FROM voice_profiles WHERE localProfileId = :profileId LIMIT 1")
    suspend fun find(profileId: String): VoiceProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: VoiceProfileEntity)

    @Query("DELETE FROM voice_profiles WHERE localProfileId = :profileId")
    suspend fun delete(profileId: String)
}

@Database(entities = [VoiceProfileEntity::class], version = 1, exportSchema = false)
abstract class VoiceProfileDatabase : RoomDatabase() {
    abstract fun voiceProfileDao(): VoiceProfileDao

    companion object {
        @Volatile private var instance: VoiceProfileDatabase? = null

        fun get(context: Context): VoiceProfileDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    VoiceProfileDatabase::class.java,
                    "phantom_voice_profiles.db"
                ).build().also { instance = it }
            }
    }
}
