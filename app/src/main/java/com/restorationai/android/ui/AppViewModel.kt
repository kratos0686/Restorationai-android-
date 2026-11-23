package com.restorationai.android.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.restorationai.android.BuildConfig
import com.restorationai.android.data.*
import kotlinx.coroutines.Job
import com.restorationai.android.report.ReportPdfExporter
import com.restorationai.android.report.ReportPdfInput
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val repository = RestorationRepository(db)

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

    val agentsList: StateFlow<List<ServiceAgentEntity>> = repository.allAgents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val agentLogsList: StateFlow<List<AgentLogEntity>> = repository.recentAgentLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val eventLogsList: StateFlow<List<EventLogEntity>> = repository.allEventLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedRoom = MutableStateFlow<RoomEntity?>(null)
    val selectedRoom: StateFlow<RoomEntity?> = _selectedRoom.asStateFlow()

    // AI Generation state
    private val _isGeneratingNarrative = MutableStateFlow(false)
    val isGeneratingNarrative: StateFlow<Boolean> = _isGeneratingNarrative.asStateFlow()

    private val _generatedReport = MutableStateFlow<String?>(null)
    val generatedReport: StateFlow<String?> = _generatedReport.asStateFlow()

    // Which generator produced generatedReport: "narrative", "compliance" or "billing".
    private val _generatedReportKind = MutableStateFlow("narrative")
    val generatedReportKind: StateFlow<String> = _generatedReportKind.asStateFlow()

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

        // Background simulation loop writing fake agent telemetry. Demo builds only.
        if (BuildConfig.DEMO_MODE) viewModelScope.launch {
            while (true) {
                delay(3000) // update an agent status every 3 seconds if active
                try {
                    repository.performSimulationTick()
                } catch (e: Exception) {
                    // Ignore transient background db errors during active re-comps
                }
            }
        }
    }

    fun clearActiveProject() {
        cancelProjectCollectors()
        _readingsList.value = emptyList()
        _roomsList.value = emptyList()
        _activeProject.value = null
        _selectedRoom.value = null
        _generatedReport.value = null
    }

    fun selectProject(project: ProjectEntity) {
        cancelProjectCollectors()
        _activeProject.value = project
        _selectedRoom.value = null
        _generatedReport.value = null
        // Clear the previous job's data right away so it never shows under the new job
        _readingsList.value = emptyList()
        _roomsList.value = emptyList()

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
                    if (_selectedRoom.value == null && rooms.isNotEmpty()) {
                        _selectedRoom.value = rooms.first()
                    }
                }
            }
        )
    }

    private fun cancelProjectCollectors() {
        projectCollectors.forEach { it.cancel() }
        projectCollectors = emptyList()
    }

    // ==========================================
    // Project and Intake operations
    // ==========================================
    fun createProject(name: String, notes: String, latitude: Double, longitude: Double) {
        viewModelScope.launch {
            val resolvedAddress = ResilientGeocoder.reverseGeocode(
                getApplication(),
                latitude,
                longitude
            )
            val newProject = ProjectEntity(
                name = name,
                address = resolvedAddress,
                latitude = latitude,
                longitude = longitude,
                notes = notes,
                status = "Active"
            )
            val id = repository.createProject(newProject)
            
            // Auto add a default room for floor planning mapping so the canvas is active immediately
            repository.addRoom(
                RoomEntity(
                    projectId = id,
                    name = "Entrance Hallway",
                    widthFt = 12,
                    heightFt = 10,
                    gridStatusString = "0,0:WET;0,1:WET;0,2:WET;1,0:WET;1,1:DRY;1,2:DRY",
                    floorMaterial = "Drywall & Commercial Tile"
                )
            )

            // Select this project
            val freshProject = repository.getProjectById(id)
            if (freshProject != null) {
                selectProject(freshProject)
            }
        }
    }

    fun addReading(type: String, areaName: String, tempF: Double, rh: Double) {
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
                vaporPressure = vp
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
    // Floorplan Mapping Canvas Operation
    // ==========================================
    fun selectRoom(room: RoomEntity) {
        _selectedRoom.value = room
    }

    fun addRoom(name: String, width: Int, height: Int, material: String) {
        val projId = _activeProject.value?.id ?: return
        viewModelScope.launch {
            val initialGrid = StringBuilder()
            // Mark some initial border sections as WET and central as DRY to demonstrate canvas interaction
            for (x in 0 until (width / 4).coerceAtLeast(1)) {
                for (y in 0 until (height / 4).coerceAtLeast(1)) {
                    initialGrid.append("$x,$y:WET;")
                }
            }
            val room = RoomEntity(
                projectId = projId,
                name = name,
                widthFt = width,
                heightFt = height,
                gridStatusString = initialGrid.toString(),
                floorMaterial = material
            )
            val id = repository.addRoom(room)
            
            _roomsList.value.find { it.id == id }?.let {
                selectRoom(it)
            }
        }
    }

    fun toggleRoomGridSquare(x: Int, y: Int) {
        val room = _selectedRoom.value ?: return
        
        // Parse current grid Status
        val gridMap = mutableMapOf<Pair<Int, Int>, String>()
        if (room.gridStatusString.isNotEmpty()) {
            room.gridStatusString.split(";").forEach { item ->
                if (item.contains(":")) {
                    val parts = item.split(":")
                    val coords = parts[0].split(",")
                    if (coords.size == 2) {
                        val cx = coords[0].toIntOrNull() ?: 0
                        val cy = coords[1].toIntOrNull() ?: 0
                        gridMap[Pair(cx, cy)] = parts[1]
                    }
                }
            }
        }

        // Toggle state: DRY -> WET -> (remove/unstated) -> DRY
        val currentStatus = gridMap[Pair(x, y)]
        when (currentStatus) {
            "WET" -> gridMap[Pair(x, y)] = "DRY"
            "DRY" -> gridMap.remove(Pair(x, y))
            null -> gridMap[Pair(x, y)] = "WET"
        }

        // Re-construct string
        val newString = gridMap.map { "${it.key.first},${it.key.second}:${it.value}" }.joinToString(";")
        val updatedRoom = room.copy(gridStatusString = newString)
        
        _selectedRoom.value = updatedRoom
        viewModelScope.launch {
            repository.updateRoom(updatedRoom)
        }
    }

    fun deleteRoom(id: Long) {
        viewModelScope.launch {
            repository.deleteRoom(id)
            if (_selectedRoom.value?.id == id) {
                _selectedRoom.value = _roomsList.value.firstOrNull { it.id != id }
            }
        }
    }

    // ==========================================
    // Monitoring Agents operations
    // ==========================================
    fun toggleAgent(type: String) {
        viewModelScope.launch {
            repository.toggleAgentStatus(type)
        }
    }

    fun forceDiagnosticsSweep() {
        viewModelScope.launch {
            repository.forceGlobalDiagnosticSweep()
        }
    }

    fun deployAgent(type: String, name: String, interval: Long, warningThreshold: Long) {
        viewModelScope.launch {
            repository.provisionCustomMonitoringAgent(type, name, interval, warningThreshold)
        }
    }

    fun clearSysLogs() {
        viewModelScope.launch {
            repository.clearLogs()
        }
    }

    // ==========================================
    // Intelligent Gemini Generation Actions
    // ==========================================
    fun runIntelligentAIGenerator(promptChoice: String) {
        val project = _activeProject.value ?: return
        val readings = _readingsList.value
        
        viewModelScope.launch {
            _isGeneratingNarrative.value = true
            _generatedReport.value = null
            _generatedReportKind.value = promptChoice
            
            // Build summary context
            val builder = StringBuilder()
            if (readings.isEmpty()) {
                builder.append("No reading logs filed for this sequence yet.")
            } else {
                readings.forEach {
                    builder.append("- Zone: ${it.areaName}, Type: ${it.type}, Temp: ${it.temperatureF}°F, RH: ${it.relativeHumidity}%, computed GPP: ${String.format("%.1f", it.gpp)}\n")
                }
            }

            val response = GeminiClient.generateDailyNarrative(
                projectName = project.name,
                address = project.address,
                notes = project.notes,
                readingsSummary = builder.toString(),
                promptChoice = promptChoice
            )
            
            _generatedReport.value = response
            _isGeneratingNarrative.value = false
        }
    }

    // ==========================================
    // Report PDF export
    // ==========================================

    /**
     * Writes a PDF of [reportBody] plus the active job's details, readings and rooms, then calls
     * [onResult] on the main thread with the file (or null if writing failed).
     * Pass jobScoped = false for portfolio-wide reports (Analytics) that are not about one job.
     */
    fun exportReportPdf(
        reportKind: String,
        reportBody: String,
        jobScoped: Boolean = true,
        onResult: (File?) -> Unit
    ) {
        if (_isExportingPdf.value) return
        val project = if (jobScoped) _activeProject.value else null
        val input = ReportPdfInput(
            project = project,
            reportKind = reportKind,
            reportTitle = reportTitleFor(reportKind),
            reportBody = reportBody,
            readings = if (project != null) _readingsList.value.filter { it.projectId == project.id } else emptyList(),
            rooms = if (project != null) _roomsList.value.filter { it.projectId == project.id } else emptyList()
        )
        viewModelScope.launch {
            _isExportingPdf.value = true
            val file = try {
                ReportPdfExporter.export(getApplication(), input)
            } catch (e: Exception) {
                android.util.Log.e("AppViewModel", "PDF export failed", e)
                null
            }
            _isExportingPdf.value = false
            onResult(file)
        }
    }

    private fun reportTitleFor(kind: String): String = when (kind) {
        "narrative" -> "Daily Drying Narrative"
        "compliance" -> "IICRC S500 Compliance Checklist"
        "billing" -> "Billing Line Items"
        "analytics" -> "S500 Operational Audit"
        else -> "Restoration Field Report"
    }
}
