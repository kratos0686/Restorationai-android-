package com.restorationai.android.ui

import com.restorationai.core.Psychrometrics
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.restorationai.android.BuildConfig
import com.restorationai.android.data.*
import com.restorationai.android.sync.ImageCompressor
import com.restorationai.android.sync.MlKitTextRecognizer
import com.restorationai.android.sync.SyncScheduler
import com.restorationai.android.sync.SyncServices
import com.restorationai.android.sync.core.MeterOcr
import com.restorationai.android.sync.core.MeterOcrRequest
import com.restorationai.android.sync.core.MeterReading
import com.restorationai.android.sync.core.SyncApi
import com.restorationai.android.sync.core.toReading
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import com.restorationai.android.report.ReportPdfExporter
import com.restorationai.android.report.ReportPdfInput
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

@OptIn(FlowPreview::class)
class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val repository = RestorationRepository(db, SyncIds.installId(application))

    // State flows
    val projectsList: StateFlow<List<ProjectEntity>> = repository.allProjects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeProject = MutableStateFlow<ProjectEntity?>(null)
    val activeProject: StateFlow<ProjectEntity?> = _activeProject.asStateFlow()

    // Map project ID to lists
    private val _readingsList = MutableStateFlow<List<ReadingEntity>>(emptyList())
    val readingsList: StateFlow<List<ReadingEntity>> = _readingsList.asStateFlow()

    private val _roomsList = MutableStateFlow<List<RoomEntity>>(emptyList())
    val roomsList: StateFlow<List<RoomEntity>> = _roomsList.asStateFlow()

    val fleetList: StateFlow<List<FleetUnitEntity>> = repository.allFleetUnits
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Machines running on any job, so a unit already on a job is not offered again. */
    val runningPlacements: StateFlow<List<Placement>> = repository.runningPlacements
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Job detail data for the active project
    private val _levelsList = MutableStateFlow<List<LevelEntity>>(emptyList())
    val levelsList: StateFlow<List<LevelEntity>> = _levelsList.asStateFlow()

    private val _moisturePointsList = MutableStateFlow<List<MoisturePointEntity>>(emptyList())
    val moisturePointsList: StateFlow<List<MoisturePointEntity>> = _moisturePointsList.asStateFlow()

    private val _equipmentList = MutableStateFlow<List<EquipmentEntity>>(emptyList())
    val equipmentList: StateFlow<List<EquipmentEntity>> = _equipmentList.asStateFlow()

    private val _tasksList = MutableStateFlow<List<TaskEntity>>(emptyList())
    val tasksList: StateFlow<List<TaskEntity>> = _tasksList.asStateFlow()

    private val _notesList = MutableStateFlow<List<JobNoteEntity>>(emptyList())
    val notesList: StateFlow<List<JobNoteEntity>> = _notesList.asStateFlow()

    private val _signaturesList = MutableStateFlow<List<SignatureEntity>>(emptyList())
    val signaturesList: StateFlow<List<SignatureEntity>> = _signaturesList.asStateFlow()

    private val _photosList = MutableStateFlow<List<PhotoEntity>>(emptyList())
    val photosList: StateFlow<List<PhotoEntity>> = _photosList.asStateFlow()

    /** Unsent changes and photos for the active job, and how the last sync went. */
    private val _pendingOps = MutableStateFlow(0)
    val pendingOps: StateFlow<Int> = _pendingOps.asStateFlow()
    private val _pendingPhotos = MutableStateFlow(0)
    val pendingPhotos: StateFlow<Int> = _pendingPhotos.asStateFlow()
    private val _syncState = MutableStateFlow<SyncStateEntity?>(null)
    val syncState: StateFlow<SyncStateEntity?> = _syncState.asStateFlow()

    /** False until API_BASE_URL is set at build time; the UI then shows "saved on this phone". */
    val syncEnabled: Boolean = SyncServices.enabled

    // AI Generation state
    private val _isGeneratingNarrative = MutableStateFlow(false)
    val isGeneratingNarrative: StateFlow<Boolean> = _isGeneratingNarrative.asStateFlow()

    private val _generatedReport = MutableStateFlow<String?>(null)
    val generatedReport: StateFlow<String?> = _generatedReport.asStateFlow()

    // PDF export state
    private val _isExportingPdf = MutableStateFlow(false)
    val isExportingPdf: StateFlow<Boolean> = _isExportingPdf.asStateFlow()

    // Collectors for the currently selected project. Cancelled whenever another
    // project is selected so an old job's data can't overwrite the new one.
    private var projectCollectors: List<Job> = emptyList()

    init {
        viewModelScope.launch {
            // Demo data only in demo builds (debug by default; see DEMO_MODE in app/build.gradle.kts)
            if (BuildConfig.DEMO_MODE) {
                repository.seedMockDatabaseIfEmpty()
            }

            // Auto select the first project
            projectsList.collect { list ->
                if (_activeProject.value == null && list.isNotEmpty()) {
                    selectProject(list.first())
                }
            }
        }

    }

    fun clearActiveProject() {
        cancelProjectCollectors()
        clearProjectData()
        _activeProject.value = null
        _generatedReport.value = null
    }

    fun selectProject(project: ProjectEntity) {
        cancelProjectCollectors()
        _activeProject.value = project
        _generatedReport.value = null
        // Clear the previous job's data right away so it never shows under the new job
        clearProjectData()

        // Collect readings and rooms for this project
        projectCollectors = listOf(
            viewModelScope.launch {
                repository.getReadingsForProject(project.id).collect {
                    _readingsList.value = it
                }
            },
            viewModelScope.launch {
                repository.getRoomsForProject(project.id).collect { rooms ->
                    _roomsList.value = rooms
                }
            },
            viewModelScope.launch {
                repository.getLevelsForProject(project.id).collect { _levelsList.value = it }
            },
            viewModelScope.launch {
                repository.getMoisturePointsForProject(project.id).collect { _moisturePointsList.value = it }
            },
            viewModelScope.launch {
                repository.getEquipmentForProject(project.id).collect { _equipmentList.value = it }
            },
            viewModelScope.launch {
                repository.getTasksForProject(project.id).collect { _tasksList.value = it }
            },
            viewModelScope.launch {
                repository.getNotesForProject(project.id).collect { _notesList.value = it }
            },
            viewModelScope.launch {
                repository.getPhotosForProject(project.id).collect { _photosList.value = it }
            },
            viewModelScope.launch {
                repository.getSignaturesForProject(project.id).collect { _signaturesList.value = it }
            },
            viewModelScope.launch {
                repository.countPendingOps(project.id).collect { _pendingOps.value = it }
            },
            viewModelScope.launch {
                repository.countPendingPhotos(project.id).collect { _pendingPhotos.value = it }
            },
            viewModelScope.launch {
                repository.observeSyncState(project.id).collect { _syncState.value = it }
            },
            // Any save queues outbox work; ask for a sync a moment later so a burst of edits goes in one run.
            viewModelScope.launch {
                combine(repository.countPendingOps(project.id), repository.countPendingPhotos(project.id)) { a, b -> a + b }
                    .debounce(2000)
                    .collect { pending -> if (pending > 0) SyncScheduler.requestSync(getApplication(), project.id) }
            }
        )
    }

    private fun clearProjectData() {
        _readingsList.value = emptyList()
        _roomsList.value = emptyList()
        _levelsList.value = emptyList()
        _moisturePointsList.value = emptyList()
        _equipmentList.value = emptyList()
        _tasksList.value = emptyList()
        _notesList.value = emptyList()
        _photosList.value = emptyList()
        _signaturesList.value = emptyList()
        _pendingOps.value = 0
        _pendingPhotos.value = 0
        _syncState.value = null
    }

    private fun cancelProjectCollectors() {
        projectCollectors.forEach { it.cancel() }
        projectCollectors = emptyList()
    }

    // ==========================================
    // Project and Intake operations
    // ==========================================
    /** Starts a job with no rooms: the tech adds the rooms that are really there. */
    fun createProject(name: String, address: String, notes: String) {
        viewModelScope.launch {
            val id = repository.createProject(
                // 0,0 means "no map position": the phone only has the typed address.
                ProjectEntity(name = name, address = address, latitude = 0.0, longitude = 0.0, notes = notes, status = "Active")
            )
            repository.addLevel(id, "Level 1")
            repository.getProjectById(id)?.let { selectProject(it) }
        }
    }

    fun addReading(type: String, areaName: String, tempF: Double, rh: Double, roomId: Long? = null) {
        val projId = _activeProject.value?.id ?: return
        viewModelScope.launch {
            val gpp = Psychrometrics.calculateGPP(tempF, rh)
            val dp = Psychrometrics.calculateDewPointF(tempF, rh)
            val vp = Psychrometrics.calculateVaporPressure(tempF, rh)
            
            val reading = ReadingEntity(
                projectId = projId,
                type = type,
                areaName = areaName,
                temperatureF = tempF,
                relativeHumidity = rh,
                gpp = gpp,
                dewPointF = dp,
                vaporPressure = vp,
                roomId = roomId
            )
            repository.addReading(reading)
        }
    }

    fun deleteReading(id: Long) {
        viewModelScope.launch {
            repository.deleteReading(id)
        }
    }

    // ==========================================
    // Rooms
    // ==========================================
    fun deleteRoom(id: Long) {
        viewModelScope.launch {
            repository.deleteRoom(id)
        }
    }

    // ==========================================
    // Job detail operations
    // ==========================================

    /** Saves edits to the active job (status, date of loss, notes...). */
    fun updateActiveProject(transform: (ProjectEntity) -> ProjectEntity) {
        val current = _activeProject.value ?: return
        val updated = transform(current)
        _activeProject.value = updated
        viewModelScope.launch { repository.updateProject(updated) }
    }

    // ==========================================
    // Photos, meter scan and sync
    // ==========================================

    /** Compresses a camera capture (2048 px, 2 MB), saves it under the job and queues the upload. */
    fun addPhoto(roomId: Long?, capture: File, caption: String = "") {
        val projId = _activeProject.value?.id ?: return
        viewModelScope.launch {
            try {
                val id = UUID.randomUUID().toString()
                val dir = File(getApplication<Application>().filesDir, "photos/$projId").apply { mkdirs() }
                val saved = withContext(Dispatchers.Default) { ImageCompressor.compress(capture, File(dir, "$id.jpg")) }
                repository.addPhoto(
                    PhotoEntity(id = id, projectId = projId, roomId = roomId, localPath = saved.absolutePath, caption = caption.trim())
                )
            } catch (e: Exception) {
                Log.e("AppViewModel", "Could not save photo", e)
            } finally {
                capture.delete()
            }
        }
    }

    fun deletePhoto(id: String) {
        viewModelScope.launch { repository.deletePhoto(id) }
    }

    /**
     * Reads a meter photo: ML Kit on the phone first, the server's /ai/meter-ocr only when that is
     * unsure and the phone is online. The result only prefills fields; the tech confirms before saving.
     */
    fun scanMeter(image: File, onResult: (MeterReading) -> Unit) {
        val app = getApplication<Application>()
        val api = SyncServices.api()
        val server = if (api == null) null else serverMeterOcr(api)
        viewModelScope.launch {
            val reading = try {
                withContext(Dispatchers.IO) {
                    // Shrink first: OCR is as good at 2048 px and the upload is smaller.
                    val small = ImageCompressor.compress(image, File(app.cacheDir, "meter-${System.currentTimeMillis()}.jpg"))
                    try {
                        MeterOcr(MlKitTextRecognizer(app), server) { SyncServices.isOnline(app) }.read(small)
                    } finally {
                        small.delete()
                    }
                }
            } catch (e: Exception) {
                Log.e("AppViewModel", "Meter scan failed", e)
                MeterReading.EMPTY
            } finally {
                image.delete()
            }
            onResult(reading)
        }
    }

    /** The backend fallback for meter OCR (POST /ai/meter-ocr). Only used when the phone is unsure and online. */
    private fun serverMeterOcr(api: SyncApi): suspend (File) -> MeterReading? = { file ->
        val b64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        api.meterOcr(MeterOcrRequest(imageBase64 = b64)).toReading()
    }

    /** Links the active job to its project id in the web app. Blank unlinks it (stops syncing). */
    fun linkProject(remoteId: String) {
        val current = _activeProject.value ?: return
        val updated = current.copy(remoteId = remoteId.trim().ifEmpty { null })
        _activeProject.value = updated
        viewModelScope.launch {
            repository.updateProject(updated)
            if (updated.remoteId != null) SyncScheduler.requestSync(getApplication(), updated.id)
        }
    }

    fun syncNow() {
        val project = _activeProject.value ?: return
        SyncScheduler.requestSync(getApplication(), project.id)
    }

    fun addLevel(name: String) {
        val projId = _activeProject.value?.id ?: return
        viewModelScope.launch { repository.addLevel(projId, name.trim().ifEmpty { "Level ${_levelsList.value.size + 1}" }) }
    }

    fun renameLevel(level: LevelEntity, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.updateLevel(level.copy(name = name.trim())) }
    }

    fun deleteLevel(id: Long) {
        viewModelScope.launch { repository.deleteLevel(id) }
    }

    /** Adds a room from the job detail screen with its full dimensions and loss classification. */
    fun addJobRoom(room: RoomEntity) {
        val projId = _activeProject.value?.id ?: return
        viewModelScope.launch {
            repository.addRoom(
                room.copy(
                    id = 0,
                    projectId = projId,
                    name = room.name.trim().ifEmpty { "Room" },
                    widthFt = room.widthFt.coerceAtLeast(1),
                    heightFt = room.heightFt.coerceAtLeast(1),
                    ceilingHeightFt = room.ceilingHeightFt.coerceAtLeast(1.0),
                    floorMaterial = room.floorMaterial.trim().ifEmpty { "Unknown" },
                    waterCategory = room.waterCategory.coerceIn(1, 3),
                    waterClass = room.waterClass.coerceIn(1, 4)
                )
            )
        }
    }

    /** Saves edits to a room's name, level, dimensions, material or classification. */
    fun updateRoomDetails(room: RoomEntity) {
        viewModelScope.launch { repository.updateRoom(room) }
    }

    fun addMoisturePoint(
        roomId: Long,
        material: String,
        location: String,
        value: Double,
        dryGoal: Double,
        pinX: Double? = null,
        pinY: Double? = null
    ) {
        val projId = _activeProject.value?.id ?: return
        viewModelScope.launch {
            repository.addMoisturePoint(
                MoisturePointEntity(
                    projectId = projId,
                    roomId = roomId,
                    material = material.trim().ifEmpty { "Unknown" },
                    location = location.trim(),
                    value = value,
                    dryGoal = dryGoal,
                    pinX = pinX?.let(MoisturePins::clamp),
                    pinY = pinY?.let(MoisturePins::clamp)
                )
            )
        }
    }

    fun deleteMoisturePoint(id: Long) {
        viewModelScope.launch { repository.deleteMoisturePoint(id) }
    }

    private val _placingEquipment = MutableStateFlow(false)
    /** True while a placement is being saved. Kept here so it survives rotation. */
    val placingEquipment: StateFlow<Boolean> = _placingEquipment.asStateFlow()

    /**
     * Places a machine. With a fleet unit, its type, tag, amps and day rate come from the fleet record.
     * [onResult] gets false when the fleet unit was already placed on a job in the meantime.
     * A call made while another placement is still saving is ignored.
     */
    fun addEquipment(
        roomId: Long,
        type: String,
        label: String,
        fleetUnitId: Long? = null,
        circuit: String = "",
        onResult: (Boolean) -> Unit = {}
    ) {
        val projId = _activeProject.value?.id ?: return
        if (!_placingEquipment.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val unit = fleetUnitId?.let { repository.getFleetUnit(it) }
                val id = repository.addEquipment(
                    EquipmentEntity(
                        projectId = projId,
                        roomId = roomId,
                        type = unit?.type ?: type,
                        label = unit?.tag ?: label.trim().ifEmpty { type },
                        fleetUnitId = unit?.id,
                        circuit = circuit.trim(),
                        ampDraw = unit?.ampDraw ?: 0.0,
                        dailyRate = unit?.dailyRate ?: 0.0
                    )
                )
                onResult(id >= 0)
            } finally {
                _placingEquipment.value = false
            }
        }
    }

    /** Marks a running machine as removed now. */
    fun stopEquipment(equipment: EquipmentEntity) {
        if (equipment.endTime != null) return
        viewModelScope.launch { repository.updateEquipment(equipment.copy(endTime = System.currentTimeMillis())) }
    }

    fun deleteEquipment(id: Long) {
        viewModelScope.launch { repository.deleteEquipment(id) }
    }

    fun addTask(title: String, dueDate: Long?) {
        val projId = _activeProject.value?.id ?: return
        if (title.isBlank()) return
        viewModelScope.launch { repository.addTask(TaskEntity(projectId = projId, title = title.trim(), dueDate = dueDate)) }
    }

    fun toggleTask(task: TaskEntity) {
        viewModelScope.launch { repository.updateTask(task.copy(isDone = !task.isDone)) }
    }

    fun deleteTask(id: Long) {
        viewModelScope.launch { repository.deleteTask(id) }
    }

    private var addingChecklistSteps = false

    /**
     * Adds the standard mitigation steps for the job's worst room category and class,
     * skipping any step already on the task list. Calls back with how many were added.
     */
    fun addChecklistSteps(onDone: (Int) -> Unit = {}) {
        val projId = _activeProject.value?.id ?: return
        if (addingChecklistSteps) return
        val (category, waterClass) = MitigationChecklist.jobCategoryAndClass(_roomsList.value.filter { it.projectId == projId })
        val titles = MitigationChecklist.stepsFor(category, waterClass).map { it.title }
        addingChecklistSteps = true
        viewModelScope.launch {
            try {
                // The repository checks the saved list again, so a second tap can't add the steps twice.
                onDone(repository.addMissingTasks(projId, titles, System.currentTimeMillis()))
            } finally {
                addingChecklistSteps = false
            }
        }
    }

    /** Saves a drawn signature as a PNG under the job and records who signed and why. */
    fun addSignature(
        signerName: String,
        signerRole: String,
        purpose: String,
        strokes: List<com.restorationai.android.report.SignatureStroke>,
        widthPx: Int,
        heightPx: Int,
        onResult: (Boolean) -> Unit = {}
    ) {
        val projId = _activeProject.value?.id ?: return
        if (signerName.isBlank() || strokes.none { it.isNotEmpty() }) return
        viewModelScope.launch {
            try {
                val dir = File(getApplication<Application>().filesDir, "signatures/$projId")
                val file = withContext(Dispatchers.Default) {
                    com.restorationai.android.report.SignatureImage.save(
                        strokes, widthPx, heightPx, File(dir, "${UUID.randomUUID()}.png")
                    )
                }
                repository.addSignature(
                    SignatureEntity(
                        projectId = projId,
                        signerName = signerName.trim(),
                        signerRole = signerRole,
                        purpose = purpose,
                        imagePath = file.absolutePath
                    )
                )
                onResult(true)
            } catch (e: Exception) {
                Log.e("AppViewModel", "Could not save signature", e)
                onResult(false)
            }
        }
    }

    fun deleteSignature(id: Long) {
        viewModelScope.launch { repository.deleteSignature(id) }
    }

    fun addNote(text: String) {
        val projId = _activeProject.value?.id ?: return
        if (text.isBlank()) return
        viewModelScope.launch { repository.addNote(JobNoteEntity(projectId = projId, text = text.trim())) }
    }

    // ---------------- Voice field log ----------------

    /** Reads a dictated or typed field log for the open job; [onResult] gets what was found, for the tech to check. */
    fun readFieldLog(text: String, onResult: (FieldLog) -> Unit) {
        val names = _roomsList.value.map { it.name }
        viewModelScope.launch {
            onResult(GeminiClient.parseFieldLog(text, names))
        }
    }

    /**
     * Saves a checked field log: an air reading when both temperature and RH are there, a moisture
     * reading when there's a room, a value and a dry goal, a to-do per task and, if asked, the words as a note.
     * Returns how many things were saved.
     */
    fun saveFieldLog(transcript: String, log: FieldLog, roomId: Long?, dryGoal: Double?, keepNote: Boolean): Int {
        if (_activeProject.value == null) return 0
        val room = _roomsList.value.firstOrNull { it.id == roomId }
        var saved = 0
        if (log.tempF != null && log.rh != null) {
            addReading("Ambient", room?.name ?: "Job site", log.tempF, log.rh, room?.id)
            saved++
        }
        if (room != null && log.mc != null && dryGoal != null) {
            addMoisturePoint(room.id, log.material ?: "", log.location ?: "", log.mc, dryGoal)
            saved++
        }
        log.tasks.filter { it.isNotBlank() }.forEach { addTask(it, null); saved++ }
        if (keepNote && transcript.isNotBlank()) {
            addNote("Voice log: ${transcript.trim()}")
            saved++
        }
        return saved
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch { repository.deleteNote(id) }
    }

    // ==========================================
    // Daily note
    // ==========================================
    /** Writes the daily note from what is logged on the open job. */
    fun writeDailyNote() {
        val project = _activeProject.value ?: return
        if (_isGeneratingNarrative.value) return
        _isGeneratingNarrative.value = true
        _generatedReport.value = null
        val logged = jobLogSummary()
        viewModelScope.launch {
            try {
                val note = GeminiClient.writeDailyNote(project.name, project.address, project.notes, logged)
                // The tech may have opened another job while this was being written.
                if (_activeProject.value?.id == project.id) _generatedReport.value = note
            } finally {
                _isGeneratingNarrative.value = false
            }
        }
    }

    /** Everything logged on the open job, as plain lines. Empty when nothing is logged. */
    private fun jobLogSummary(): String {
        val builder = StringBuilder()
        val readings = _readingsList.value.sortedBy { it.dateRecorded }
        if (readings.isNotEmpty()) {
            builder.append("Air readings:\n")
            readings.forEach {
                builder.append("- ${formatDateTime(it.dateRecorded)} ${it.areaName} (${it.type}): ${it.temperatureF}°F, ${it.relativeHumidity}% RH, ${String.format(Locale.US, "%.1f", it.gpp)} GPP\n")
            }
        }
        appendJobDetailSummary(builder)
        val open = _tasksList.value.filter { !it.isDone }
        val done = _tasksList.value.filter { it.isDone }
        if (done.isNotEmpty()) builder.append("Done:\n").also { done.forEach { t -> builder.append("- ${t.title}\n") } }
        if (open.isNotEmpty()) builder.append("Still to do:\n").also { open.forEach { t -> builder.append("- ${t.title}\n") } }
        if (_notesList.value.isNotEmpty()) {
            builder.append("Notes:\n")
            _notesList.value.sortedBy { it.createdAt }.forEach { builder.append("- ${formatDateTime(it.createdAt)}: ${it.text}\n") }
        }
        if (_photosList.value.isNotEmpty()) builder.append("Photos taken: ${_photosList.value.size}\n")
        return builder.toString()
    }

    /** Adds rooms, moisture points and equipment for the active job to the AI prompt context. */
    private fun appendJobDetailSummary(builder: StringBuilder) {
        val rooms = _roomsList.value
        if (rooms.isEmpty()) return
        val levelNames = _levelsList.value.associate { it.id to it.name }
        val moisture = _moisturePointsList.value
        val equipment = _equipmentList.value
        builder.append("Rooms:\n")
        rooms.forEach { room ->
            val area = room.widthFt.toDouble() * room.heightFt
            builder.append(
                "- ${room.name} (${levelNames[room.levelId] ?: "no level"}): ${room.widthFt}x${room.heightFt} ft, " +
                    "${room.ceilingHeightFt} ft ceiling, ${String.format("%.0f", area)} SF, ${room.floorMaterial}, " +
                    "Category ${room.waterCategory}, Class ${room.waterClass}\n"
            )
            moisture.filter { it.roomId == room.id }
                .groupBy { it.material to it.location }
                .values.forEach { history ->
                    val latest = history.maxByOrNull { it.dateRecorded } ?: return@forEach
                    builder.append("  - Moisture ${latest.material} ${latest.location}: ${latest.value} (goal ${latest.dryGoal}, ${history.size} readings)\n")
                }
            equipment.filter { it.roomId == room.id }.forEach { e ->
                builder.append("  - Equipment ${e.label} ${e.type}: ${if (e.endTime == null) "running" else "removed"}\n")
            }
        }
    }

    // ==========================================
    // Report PDF export
    // ==========================================

    /**
     * Writes a PDF of [reportBody] plus the open job's details, readings and rooms, then calls
     * [onResult] on the main thread with the file (or null if writing failed).
     */
    fun exportReportPdf(reportBody: String, onResult: (File?) -> Unit) {
        if (_isExportingPdf.value) return
        val project = _activeProject.value ?: return
        val input = ReportPdfInput(
            project = project,
            reportKind = "daily note",
            reportTitle = "Daily Mitigation Note",
            reportBody = reportBody,
            readings = _readingsList.value.filter { it.projectId == project.id },
            rooms = _roomsList.value.filter { it.projectId == project.id },
            signatures = _signaturesList.value.filter { it.projectId == project.id },
            moisturePoints = _moisturePointsList.value.filter { it.projectId == project.id }
        )
        viewModelScope.launch {
            _isExportingPdf.value = true
            val file = try {
                ReportPdfExporter.export(getApplication(), input)
            } catch (e: Exception) {
                Log.e("AppViewModel", "PDF export failed", e)
                null
            }
            _isExportingPdf.value = false
            onResult(file)
        }
    }
}
