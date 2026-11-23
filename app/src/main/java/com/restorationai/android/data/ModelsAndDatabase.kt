package com.restorationai.android.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

// ==========================================
// 1. Entities
// ==========================================

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val notes: String,
    val status: String, // "Active" or "Completed"
    val dateCreated: Long = System.currentTimeMillis()
)

@Entity(tableName = "readings")
data class ReadingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val type: String, // "Ambient", "Inlet", "Outlet", "HVAC"
    val areaName: String, // e.g. "Main Basement"
    val temperatureF: Double,
    val relativeHumidity: Double,
    val gpp: Double,
    val dewPointF: Double,
    val vaporPressure: Double,
    val dateRecorded: Long = System.currentTimeMillis()
)

@Entity(tableName = "rooms")
data class RoomEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val name: String,
    val widthFt: Int,
    val heightFt: Int,
    // Format: "x,y:WET;x,y:DRY"
    val gridStatusString: String = "",
    val floorMaterial: String = "Concrete",
    val dryGoalGpp: Double = 40.0
)

@Entity(tableName = "service_agents")
data class ServiceAgentEntity(
    @PrimaryKey val type: String, // "Frontend Client", "API Server", "Gemini", "IoT Telemetry", "EventBus"
    val name: String,
    val status: String, // "Active", "Paused", "Error"
    val telemetryIntervalMs: Long,
    val warningThresholdMs: Long,
    val cpuUsage: Double,
    val ramUsageMb: Double,
    val latencyMs: Long,
    val lastRunTimestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_logs")
data class AgentLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val agentType: String,
    val message: String,
    val isWarning: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "event_logs")
data class EventLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String, // "BILLING", "COMPLIANCE", "EQ_UPDATE", "SYSTEM"
    val message: String,
    val payload: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

// ==========================================
// 2. DAOs
// ==========================================

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY dateCreated DESC")
    fun getAllProjectsFlow(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun getProjectById(id: Long): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: ProjectEntity): Long

    @Update
    suspend fun updateProject(project: ProjectEntity)

    @Delete
    suspend fun deleteProject(project: ProjectEntity)
}

@Dao
interface ReadingDao {
    @Query("SELECT * FROM readings WHERE projectId = :projectId ORDER BY dateRecorded DESC")
    fun getReadingsForProject(projectId: Long): Flow<List<ReadingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReading(reading: ReadingEntity): Long

    @Query("DELETE FROM readings WHERE id = :id")
    suspend fun deleteReading(id: Long)
}

@Dao
interface RoomDao {
    @Query("SELECT * FROM rooms WHERE projectId = :projectId ORDER BY id ASC")
    fun getRoomsForProject(projectId: Long): Flow<List<RoomEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoom(room: RoomEntity): Long

    @Update
    suspend fun updateRoom(room: RoomEntity)

    @Query("DELETE FROM rooms WHERE id = :id")
    suspend fun deleteRoom(id: Long)
}

@Dao
interface AgentDao {
    @Query("SELECT * FROM service_agents")
    fun getAllAgentsFlow(): Flow<List<ServiceAgentEntity>>

    @Query("SELECT * FROM service_agents WHERE type = :type")
    suspend fun getAgentByType(type: String): ServiceAgentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAgent(agent: ServiceAgentEntity)

    @Query("SELECT * FROM agent_logs ORDER BY timestamp DESC LIMIT 100")
    fun getRecentAgentLogsFlow(): Flow<List<AgentLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAgentLog(log: AgentLogEntity)

    @Query("DELETE FROM agent_logs")
    suspend fun clearAgentLogs()
}

@Dao
interface EventDao {
    @Query("SELECT * FROM event_logs ORDER BY timestamp DESC LIMIT 150")
    fun getAllEventLogsFlow(): Flow<List<EventLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEventLog(event: EventLogEntity)

    @Query("DELETE FROM event_logs")
    suspend fun clearEventLogs()
}

// ==========================================
// 3. Database
// ==========================================

@Database(
    entities = [
        ProjectEntity::class,
        ReadingEntity::class,
        RoomEntity::class,
        ServiceAgentEntity::class,
        AgentLogEntity::class,
        EventLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun readingDao(): ReadingDao
    abstract fun roomDao(): RoomDao
    abstract fun agentDao(): AgentDao
    abstract fun eventDao(): EventDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "restoration_ai_db"
                ).fallbackToDestructiveMigration().build()
                INSTANCE = instance
                instance
            }
        }
    }
}
