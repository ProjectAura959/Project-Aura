package com.example.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import com.example.model.GeoPoint
import com.example.model.SavedTrackSummary
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "saved_tracks")
data class SavedTrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val distanceMeters: Double,
    val pointCount: Int
)

@Entity(
    tableName = "track_points",
    foreignKeys = [
        ForeignKey(
            entity = SavedTrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("trackId")]
)
data class TrackPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val seq: Int,
    val lat: Double,
    val lon: Double,
    val altitudeM: Double?,
    val timestampMs: Long
)

@Dao
interface TrackDao {
    @Query("SELECT * FROM saved_tracks ORDER BY endedAtMs DESC")
    fun observeTracks(): Flow<List<SavedTrackEntity>>

    @Insert
    suspend fun insertTrack(track: SavedTrackEntity): Long

    @Insert
    suspend fun insertPoints(points: List<TrackPointEntity>)

    @Query("SELECT * FROM track_points WHERE trackId = :trackId ORDER BY seq ASC")
    suspend fun getPoints(trackId: Long): List<TrackPointEntity>

    @Query("DELETE FROM saved_tracks WHERE id = :trackId")
    suspend fun deleteTrack(trackId: Long)

    @Transaction
    suspend fun saveTrackWithPoints(
        name: String,
        startedAtMs: Long,
        endedAtMs: Long,
        distanceMeters: Double,
        points: List<GeoPoint>
    ): Long {
        val trackId = insertTrack(
            SavedTrackEntity(
                name = name,
                startedAtMs = startedAtMs,
                endedAtMs = endedAtMs,
                distanceMeters = distanceMeters,
                pointCount = points.size
            )
        )
        insertPoints(
            points.mapIndexed { idx, p ->
                TrackPointEntity(
                    trackId = trackId,
                    seq = idx,
                    lat = p.lat,
                    lon = p.lon,
                    altitudeM = p.altitudeM,
                    timestampMs = p.timestampMs
                )
            }
        )
        return trackId
    }
}

fun SavedTrackEntity.toSummary(): SavedTrackSummary = SavedTrackSummary(
    id = id,
    name = name,
    startedAtMs = startedAtMs,
    endedAtMs = endedAtMs,
    distanceMeters = distanceMeters,
    pointCount = pointCount
)

fun TrackPointEntity.toGeoPoint(): GeoPoint = GeoPoint(
    lat = lat,
    lon = lon,
    timestampMs = timestampMs,
    altitudeM = altitudeM
)

@Database(
    entities = [SavedTrackEntity::class, TrackPointEntity::class],
    version = 1,
    exportSchema = false
)
abstract class TrackDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao

    companion object {
        @Volatile
        private var INSTANCE: TrackDatabase? = null

        fun getInstance(context: Context): TrackDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TrackDatabase::class.java,
                    "aura_gps_tracks.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
