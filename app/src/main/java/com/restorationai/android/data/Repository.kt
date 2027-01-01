package com.restorationai.android.data

import com.restorationai.core.Psychrometrics
import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * @param installId this phone's random id (SyncIds.installId), used to build sync ids that do not
 * collide with other phones. Tests can leave the default.
 */
class RestorationRepository(private val db: AppDatabase, private val installId: String = "local") {

    private val projectDao = db.projectDao()
    private val readingDao = db.readingDao()
    private val roomDao = db.roomDao()
    private val jobDao = db.jobDetailDao()
    private val syncDao = db.syncDao()
    private val crewDao = db.crewDao()
    private val fleetDao = db.fleetDao()
    private val outbox = Outbox(syncDao)

    val allProjects: Flow<List<ProjectEntity>> = projectDao.getAllProjectsFlow()

    fun getReadingsForProject(projectId: Long): Flow<List<ReadingEntity>> =
        readingDao.getReadingsForProject(projectId)

    fun getRoomsForProject(projectId: Long): Flow<List<RoomEntity>> =
        roomDao.getRoomsForProject(projectId)

    suspend fun getProjectById(id: Long): ProjectEntity? = projectDao.getProjectById(id)

    fun getLevelsForProject(projectId: Long): Flow<List<LevelEntity>> = jobDao.getLevelsForProject(projectId)
    fun getMoisturePointsForProject(projectId: Long): Flow<List<MoisturePointEntity>> = jobDao.getMoisturePointsForProject(projectId)
    fun getEquipmentForProject(projectId: Long): Flow<List<EquipmentEntity>> = jobDao.getEquipmentForProject(projectId)
    fun getTasksForProject(projectId: Long): Flow<List<TaskEntity>> = jobDao.getTasksForProject(projectId)
    fun getNotesForProject(projectId: Long): Flow<List<JobNoteEntity>> = jobDao.getNotesForProject(projectId)
    fun getPhotosForProject(projectId: Long): Flow<List<PhotoEntity>> = syncDao.getPhotosForProject(projectId)
    fun countPendingOps(projectId: Long): Flow<Int> = syncDao.countPendingOps(projectId)
    fun countPendingPhotos(projectId: Long): Flow<Int> = syncDao.countPendingPhotos(projectId)
    fun observeSyncState(projectId: Long): Flow<SyncStateEntity?> = syncDao.observeSyncState(projectId)

    // ==========================================
    // Sync payloads. Every change below writes its row and its outbox op in one transaction,
    // so a process kill mid-save leaves both or neither.
    // ==========================================
    private fun roomKey(roomId: Long) = SyncIds.room(installId, roomId)
    private fun parentKey(projectId: Long, roomId: Long?) = SyncIds.parent(installId, projectId, roomId)

    private fun roomPatch(room: RoomEntity): Map<String, Any?> = mapOf(
        "name" to room.name,
        "widthFt" to room.widthFt,
        "lengthFt" to room.heightFt,
        "ceilingHeightFt" to room.ceilingHeightFt,
        "floorMaterial" to room.floorMaterial,
        "waterCategory" to room.waterCategory,
        "waterClass" to room.waterClass,
        "dryGoalGpp" to room.dryGoalGpp
    )

    private fun readingId(r: ReadingEntity) = SyncIds.reading(parentKey(r.projectId, r.roomId), r.dateRecorded)
    private fun moistureId(p: MoisturePointEntity) = SyncIds.moisture(roomKey(p.roomId), p.dateRecorded)

    /**
     * Adds demo jobs if the database is empty. Demo builds only.
     */
    suspend fun seedMockDatabaseIfEmpty() = withContext(Dispatchers.IO) {
        val existingProjects = projectDao.getAllProjectsFlow().first()
        if (existingProjects.isEmpty()) {
            Log.d("Repository", "Seeding database with demo jobs...")

            // 1. Insert Projects
            val proj1Id = projectDao.insertProject(
                ProjectEntity(
                    name = "Oakwood Commercial Plaza Flood",
                    address = "1402 N Oakwood Blvd, Suite B, Cleveland, OH",
                    latitude = 41.4993,
                    longitude = -81.6944,
                    notes = "Severe Class 3 water intrusion spanning administrative rooms. Concrete floor subgrade and drywall panels saturated up to 3 feet high. Immediate isolation enclosure erected.",
                    status = "Active"
                )
            )

            val proj2Id = projectDao.insertProject(
                ProjectEntity(
                    name = "Highland Residential Basement Water Back-up",
                    address = "294 West Ridge Dr, Fairview, OH",
                    latitude = 41.442,
                    longitude = -81.859,
                    notes = "Category 3 black water back-up due to storm sewer fail-over. Engineered wood floor floating layer requires complete extraction. Containment zone isolating first floor.",
                    status = "Active"
                )
            )

            val proj3Id = projectDao.insertProject(
                ProjectEntity(
                    name = "Legacy Medical Centre Pipe Burst",
                    address = "805 Medical Plaza Dr, Medina, OH",
                    latitude = 41.139,
                    longitude = -81.862,
                    notes = "Copper coolant feed-line rupture. Commercial carpet tiles on self-leveling gypcrete base. Fast drying required to protect high-value MRI machinery and prevent facility downtime.",
                    status = "Completed"
                )
            )

            // 2. Insert Levels and Rooms
            val proj1Level = jobDao.insertLevel(LevelEntity(projectId = proj1Id, name = "Level 1", sortOrder = 0))
            val proj2Level = jobDao.insertLevel(LevelEntity(projectId = proj2Id, name = "Basement", sortOrder = 0))

            val adminRoomId = roomDao.insertRoom(
                RoomEntity(
                    projectId = proj1Id,
                    levelId = proj1Level,
                    waterCategory = 2,
                    waterClass = 3,
                    ceilingHeightFt = 10.0,
                    name = "Main Admin Open Space (Grid A)",
                    widthFt = 40,
                    heightFt = 30,
                    gridStatusString = "0,0:WET;0,1:WET;0,2:WET;1,0:WET;1,1:WET;1,2:WET;2,0:WET;2,1:WET;2,2:DRY;3,0:DRY;3,1:DRY;3,2:DRY",
                    floorMaterial = "Concrete",
                    dryGoalGpp = 40.0
                )
            )

            val serverRoomId = roomDao.insertRoom(
                RoomEntity(
                    projectId = proj1Id,
                    levelId = proj1Level,
                    name = "Server & Telecom Enclosure",
                    widthFt = 15,
                    heightFt = 12,
                    gridStatusString = "0,0:WET;0,1:DRY;1,0:DRY;1,1:DRY",
                    floorMaterial = "Raised Ceramic Tiles",
                    dryGoalGpp = 35.0
                )
            )

            val recRoomId = roomDao.insertRoom(
                RoomEntity(
                    projectId = proj2Id,
                    levelId = proj2Level,
                    waterCategory = 3,
                    waterClass = 2,
                    name = "Recreation Center",
                    widthFt = 25,
                    heightFt = 20,
                    gridStatusString = "0,0:WET;0,1:WET;0,2:WET;1,0:WET;1,1:WET;1,2:WET;2,0:WET;2,1:WET;2,2:WET;3,0:WET;3,1:WET;3,2:WET",
                    floorMaterial = "Engineered Hardwood",
                    dryGoalGpp = 38.0
                )
            )

            // Moisture points, equipment, tasks and notes so the demo job detail screen has data
            val day = 86400000L
            val now = System.currentTimeMillis()
            listOf(
                MoisturePointEntity(projectId = proj1Id, roomId = adminRoomId, material = "Drywall", location = "North wall 12in", value = 38.0, dryGoal = 12.0, dateRecorded = now - day * 2, pinX = 0.5, pinY = 0.06, spotNumber = 1),
                MoisturePointEntity(projectId = proj1Id, roomId = adminRoomId, material = "Drywall", location = "North wall 12in", value = 21.0, dryGoal = 12.0, dateRecorded = now - day, pinX = 0.5, pinY = 0.06, spotNumber = 1),
                MoisturePointEntity(projectId = proj1Id, roomId = adminRoomId, material = "Concrete", location = "Center slab", value = 6.5, dryGoal = 4.0, dateRecorded = now - day, pinX = 0.45, pinY = 0.55, spotNumber = 2),
                MoisturePointEntity(projectId = proj1Id, roomId = serverRoomId, material = "Subfloor", location = "Under rack B", value = 14.0, dryGoal = 15.0, dateRecorded = now - day, pinX = 0.7, pinY = 0.4, spotNumber = 1),
                MoisturePointEntity(projectId = proj2Id, roomId = recRoomId, material = "Engineered wood", location = "East corner", value = 32.0, dryGoal = 10.0, dateRecorded = now - day, pinX = 0.92, pinY = 0.1, spotNumber = 1)
            ).forEach { jobDao.insertMoisturePoint(it) }
            listOf(
                EquipmentEntity(projectId = proj1Id, roomId = adminRoomId, type = "Air Mover", label = "A1", startTime = now - day * 2),
                EquipmentEntity(projectId = proj1Id, roomId = adminRoomId, type = "Air Mover", label = "A2", startTime = now - day * 2),
                EquipmentEntity(projectId = proj1Id, roomId = adminRoomId, type = "Dehumidifier", label = "XL-2", startTime = now - day * 2),
                EquipmentEntity(projectId = proj1Id, roomId = serverRoomId, type = "Air Scrubber", label = "S1", startTime = now - day * 2, endTime = now - day),
                EquipmentEntity(projectId = proj2Id, roomId = recRoomId, type = "Dehumidifier", label = "D1", startTime = now - day)
            ).forEach { jobDao.insertEquipment(it) }
            jobDao.insertTask(TaskEntity(projectId = proj1Id, title = "Cut flood line at 24in in admin space", isDone = true))
            jobDao.insertTask(TaskEntity(projectId = proj1Id, title = "Daily moisture check", dueDate = (now / day + 1) * day))
            jobDao.insertTask(TaskEntity(projectId = proj1Id, title = "Send photos to adjuster"))
            jobDao.insertNote(JobNoteEntity(projectId = proj1Id, text = "Owner approved removal of baseboards in admin space.", createdAt = now - day))

            // 3. Insert Historical Psychrometric Logs
            readingDao.insertReading(
                ReadingEntity(
                    projectId = proj1Id,
                    roomId = adminRoomId,
                    type = "Ambient",
                    areaName = "Main Admin Open Space",
                    temperatureF = 84.5,
                    relativeHumidity = 76.0,
                    gpp = Psychrometrics.calculateGPP(84.5, 76.0),
                    dewPointF = Psychrometrics.calculateDewPointF(84.5, 76.0),
                    vaporPressure = Psychrometrics.calculateVaporPressure(84.5, 76.0),
                    dateRecorded = System.currentTimeMillis() - 86400000 * 2 // 2 days ago
                )
            )

            readingDao.insertReading(
                ReadingEntity(
                    projectId = proj1Id,
                    type = "Inlet",
                    areaName = "Dehumidifier XL-2",
                    temperatureF = 85.0,
                    relativeHumidity = 72.0,
                    gpp = Psychrometrics.calculateGPP(85.0, 72.0),
                    dewPointF = Psychrometrics.calculateDewPointF(85.0, 72.0),
                    vaporPressure = Psychrometrics.calculateVaporPressure(85.0, 72.0),
                    dateRecorded = System.currentTimeMillis() - 86400000 // 1 day ago
                )
            )

            readingDao.insertReading(
                ReadingEntity(
                    projectId = proj1Id,
                    type = "Outlet",
                    areaName = "Dehumidifier XL-2",
                    temperatureF = 95.0,
                    relativeHumidity = 36.0,
                    gpp = Psychrometrics.calculateGPP(95.0, 36.0),
                    dewPointF = Psychrometrics.calculateDewPointF(95.0, 36.0),
                    vaporPressure = Psychrometrics.calculateVaporPressure(95.0, 36.0),
                    dateRecorded = System.currentTimeMillis() - 86400000 // 1 day ago
                )
            )

            readingDao.insertReading(
                ReadingEntity(
                    projectId = proj2Id,
                    roomId = recRoomId,
                    type = "Ambient",
                    areaName = "Basement Recreation Center",
                    temperatureF = 72.0,
                    relativeHumidity = 88.0,
                    gpp = Psychrometrics.calculateGPP(72.0, 88.0),
                    dewPointF = Psychrometrics.calculateDewPointF(72.0, 88.0),
                    vaporPressure = Psychrometrics.calculateVaporPressure(72.0, 88.0),
                    dateRecorded = System.currentTimeMillis() - 40000000
                )
            )
        }
    }

    // ==========================================
    // Project operations
    // ==========================================
    suspend fun createProject(project: ProjectEntity): Long = withContext(Dispatchers.IO) {
        val id = projectDao.insertProject(project)
        id
    }

    suspend fun updateProject(project: ProjectEntity) = db.withTransaction {
        projectDao.updateProject(project)
        // A finished job frees the crews that were on it.
        if (project.status == "Completed") crewDao.releaseFromProject(project.id, System.currentTimeMillis())
    }

    // Crew dispatch (company roster, not tied to one job)

    // Company equipment fleet
    val allFleetUnits: Flow<List<FleetUnitEntity>> = fleetDao.getAll()

    val runningPlacements: Flow<List<Placement>> = fleetDao.getRunningPlacements()

    suspend fun getFleetUnit(id: Long): FleetUnitEntity? = withContext(Dispatchers.IO) { fleetDao.get(id) }

    suspend fun addReading(reading: ReadingEntity): Long = db.withTransaction {
        val id = readingDao.insertReading(reading)
        // Raw temp (F) and RH are what count; the server recomputes GPP and dew point.
        outbox.put(
            projectId = reading.projectId,
            id = readingId(reading),
            kind = "reading",
            parentId = parentKey(reading.projectId, reading.roomId),
            patch = mapOf(
                "type" to reading.type,
                "areaName" to reading.areaName,
                "temp" to reading.temperatureF,
                "rh" to reading.relativeHumidity,
                "gpp" to reading.gpp,
                "dewPoint" to reading.dewPointF,
                "timestamp" to reading.dateRecorded
            ),
            now = reading.dateRecorded
        )
        id
    }

    suspend fun deleteReading(id: Long) = db.withTransaction {
        val reading = readingDao.getReading(id) ?: return@withTransaction
        readingDao.deleteReading(id)
        outbox.put(reading.projectId, readingId(reading), "reading", parentKey(reading.projectId, reading.roomId), emptyMap(), delete = true)
    }

    suspend fun addRoom(room: RoomEntity): Long = db.withTransaction {
        val id = roomDao.insertRoom(room)
        outbox.put(room.projectId, roomKey(id), "room", SyncIds.job(installId, room.projectId), roomPatch(room))
        id
    }

    suspend fun updateRoom(room: RoomEntity) = db.withTransaction {
        val before = roomDao.getRoom(room.id)
        roomDao.updateRoom(room)
        // Wet/dry grid taps change nothing the server stores, so they queue no op.
        if (before == null || roomPatch(before) != roomPatch(room)) {
            outbox.put(room.projectId, roomKey(room.id), "room", SyncIds.job(installId, room.projectId), roomPatch(room))
        }
    }

    /** Deletes the room with its moisture points and equipment. Its readings stay on the job. */
    suspend fun deleteRoom(id: Long) = db.withTransaction {
        roomDao.getRoom(id)?.let { room ->
            outbox.put(room.projectId, roomKey(id), "room", SyncIds.job(installId, room.projectId), emptyMap(), delete = true)
        }
        syncDao.unassignPhotosFromRoom(id) // photos stay on the job
        jobDao.deleteMoisturePointsForRoom(id)
        jobDao.deleteEquipmentForRoom(id)
        jobDao.unassignReadingsFromRoom(id)
        roomDao.deleteRoom(id)
    }

    // ==========================================
    // Job detail operations (levels, moisture, equipment, tasks, notes)
    // ==========================================
    suspend fun addLevel(projectId: Long, name: String): Long = withContext(Dispatchers.IO) {
        val order = jobDao.countLevels(projectId)
        jobDao.insertLevel(LevelEntity(projectId = projectId, name = name, sortOrder = order))
    }

    suspend fun updateLevel(level: LevelEntity) = withContext(Dispatchers.IO) {
        jobDao.updateLevel(level)
    }

    /** Deletes the level; its rooms are kept and moved to "No level". */
    suspend fun deleteLevel(id: Long) = db.withTransaction {
        jobDao.unassignRoomsFromLevel(id)
        jobDao.deleteLevel(id)
    }

    /**
     * Saves a reading. A reading at an existing spot (same room, material and location) keeps that spot's
     * pin number; a new spot gets the next number in the room, so numbers never shift.
     */
    suspend fun addMoisturePoint(point: MoisturePointEntity): Long = db.withTransaction {
        // The number always comes from the room, material and location, never from the caller, so a stale
        // number can't merge this reading into another pin.
        val number = jobDao.getSpotNumber(point.roomId, point.material, point.location)
            ?: (jobDao.getMaxSpotNumber(point.roomId) + 1)
        val id = jobDao.insertMoisturePoint(point.copy(spotNumber = number))
        outbox.put(
            projectId = point.projectId,
            id = moistureId(point),
            kind = "materialReading",
            parentId = roomKey(point.roomId),
            patch = mapOf(
                "material" to point.material,
                "location" to point.location,
                "value" to point.value,
                "dryGoal" to point.dryGoal,
                "timestamp" to point.dateRecorded
            ),
            now = point.dateRecorded
        )
        id
    }

    suspend fun deleteMoisturePoint(id: Long) = db.withTransaction {
        val point = jobDao.getMoisturePoint(id) ?: return@withTransaction
        jobDao.deleteMoisturePoint(id)
        outbox.put(point.projectId, moistureId(point), "materialReading", roomKey(point.roomId), emptyMap(), delete = true)
    }

    // ==========================================
    // Photos
    // ==========================================
    /** Saves an already-compressed photo and queues it for upload, in one transaction. */
    suspend fun addPhoto(photo: PhotoEntity) = db.withTransaction {
        syncDao.insertPhoto(photo)
        outbox.put(
            projectId = photo.projectId,
            id = photo.id,
            kind = "photo",
            parentId = parentKey(photo.projectId, photo.roomId),
            patch = mapOf(
                "url" to "file://${photo.localPath}", // replaced by the durable URL once uploaded
                "pendingMediaId" to photo.id,
                "caption" to photo.caption,
                "timestamp" to photo.createdAt
            ),
            now = photo.createdAt
        )
    }

    /** Removes the photo row, queues the delete, then removes the file from the device. */
    suspend fun deletePhoto(id: String) {
        val photo = db.withTransaction {
            val existing = syncDao.getPhoto(id) ?: return@withTransaction null
            syncDao.deletePhoto(id)
            outbox.put(existing.projectId, id, "photo", parentKey(existing.projectId, existing.roomId), emptyMap(), delete = true)
            existing
        } ?: return
        withContext(Dispatchers.IO) { java.io.File(photo.localPath).delete() }
    }

    /**
     * Places a machine. Returns -1 and places nothing when it is a fleet unit that is already running
     * on a job, so one physical unit can't be on two jobs at once.
     */
    suspend fun addEquipment(equipment: EquipmentEntity): Long = db.withTransaction {
        val unitId = equipment.fleetUnitId
        if (unitId != null && fleetDao.countRunning(unitId) > 0) return@withTransaction -1L
        val id = jobDao.insertEquipment(equipment)
        id
    }

    suspend fun updateEquipment(equipment: EquipmentEntity) = withContext(Dispatchers.IO) {
        jobDao.updateEquipment(equipment)
    }

    suspend fun deleteEquipment(id: Long) = withContext(Dispatchers.IO) {
        jobDao.deleteEquipment(id)
    }

    suspend fun addTask(task: TaskEntity): Long = withContext(Dispatchers.IO) {
        jobDao.insertTask(task)
    }

    /** Adds the titles the job doesn't already have (case ignored), in order. Returns how many were added. */
    suspend fun addMissingTasks(projectId: Long, titles: List<String>, createdAt: Long): Int = db.withTransaction {
        val have = jobDao.getTaskTitles(projectId).map { it.trim().lowercase() }.toMutableSet()
        var added = 0
        titles.forEach { title ->
            if (have.add(title.trim().lowercase())) {
                // createdAt keeps the steps in phase order on the list
                jobDao.insertTask(TaskEntity(projectId = projectId, title = title, createdAt = createdAt + added))
                added++
            }
        }
        added
    }

    suspend fun updateTask(task: TaskEntity) = withContext(Dispatchers.IO) {
        jobDao.updateTask(task)
    }

    suspend fun deleteTask(id: Long) = withContext(Dispatchers.IO) {
        jobDao.deleteTask(id)
    }

    suspend fun addNote(note: JobNoteEntity): Long = withContext(Dispatchers.IO) {
        jobDao.insertNote(note)
    }

    suspend fun deleteNote(id: Long) = withContext(Dispatchers.IO) {
        jobDao.deleteNote(id)
    }

    fun getSignaturesForProject(projectId: Long): Flow<List<SignatureEntity>> = jobDao.getSignaturesForProject(projectId)

    suspend fun addSignature(signature: SignatureEntity): Long = withContext(Dispatchers.IO) {
        jobDao.insertSignature(signature)
    }

    /** Deletes the sign-off, then its PNG, so a failed delete never leaves a sign-off without its image. */
    suspend fun deleteSignature(id: Long) = withContext(Dispatchers.IO) {
        val path = jobDao.getSignature(id)?.imagePath
        jobDao.deleteSignature(id)
        path?.let { java.io.File(it).delete() }
    }
}
