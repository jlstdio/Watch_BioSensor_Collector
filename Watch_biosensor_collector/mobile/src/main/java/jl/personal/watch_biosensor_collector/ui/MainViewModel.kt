package jl.personal.watch_biosensor_collector.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.wearable.Wearable
import jl.personal.watch_biosensor_collector.common.DataLayerPaths
import jl.personal.watch_biosensor_collector.data.CsvExporter
import jl.personal.watch_biosensor_collector.data.SensorDataRepository
import jl.personal.watch_biosensor_collector.service.WearableDataListenerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray

class MainViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        const val TAG = "MainViewModel"
    }

    private val context = application.applicationContext
    private val messageClient = Wearable.getMessageClient(context)
    private val nodeClient = Wearable.getNodeClient(context)

    private var csvExporter: CsvExporter? = null

    // UI Screen state
    enum class Screen { SELECTION, RECORDING }

    private val _currentScreen = MutableStateFlow(Screen.SELECTION)
    val currentScreen: StateFlow<Screen> = _currentScreen.asStateFlow()

    // Status message
    private val _statusMessage = MutableStateFlow("")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    // Saved file path
    private val _savedFilePath = MutableStateFlow<String?>(null)
    val savedFilePath: StateFlow<String?> = _savedFilePath.asStateFlow()

    val availableSensors = SensorDataRepository.availableSensors
    val isWatchConnected = SensorDataRepository.isWatchConnected
    val isRecording = SensorDataRepository.isRecording
    val watchNodeName = SensorDataRepository.watchNodeName
    val chartUpdateTrigger = SensorDataRepository.chartUpdateTrigger

    init {
        connectToWatch()

        // Observe sensor list updates to clear the "waiting" status
        viewModelScope.launch {
            availableSensors.collectLatest { sensors ->
                if (sensors.isNotEmpty() && _statusMessage.value == "Waiting for sensor list...") {
                    _statusMessage.value = "Select sensors and press record"
                }
            }
        }
    }

    fun connectToWatch() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                _statusMessage.value = "Connecting to watch..."
                val nodes = nodeClient.connectedNodes.await()
                val watchNode = nodes.firstOrNull()

                if (watchNode != null) {
                    SensorDataRepository.updateWatchConnection(watchNode.id, watchNode.displayName)
                    _statusMessage.value = "Connected to ${watchNode.displayName}"
                    requestSensorList(watchNode.id)
                } else {
                    SensorDataRepository.updateWatchConnection(null, null)
                    _statusMessage.value = "No watch connected. Make sure your watch is paired and nearby."
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to connect", e)
                _statusMessage.value = "Connection failed: ${e.message}"
            }
        }
    }

    private suspend fun requestSensorList(nodeId: String) {
        try {
            _statusMessage.value = "Requesting sensor list from watch..."
            messageClient.sendMessage(
                nodeId,
                DataLayerPaths.SENSOR_LIST_REQUEST,
                byteArrayOf()
            ).await()
            _statusMessage.value = "Waiting for sensor list..."
        } catch (e: Exception) {
            Log.e(TAG, "Failed to request sensor list", e)
            _statusMessage.value = "Failed to request sensors: ${e.message}"
        }
    }

    fun toggleSensorSelection(sensorType: Int) {
        SensorDataRepository.toggleSensorSelection(sensorType)
    }

    fun selectAllSensors() {
        SensorDataRepository.selectAllSensors()
    }

    fun deselectAllSensors() {
        SensorDataRepository.deselectAllSensors()
    }

    fun startRecording() {
        val selectedTypes = SensorDataRepository.getSelectedSensorTypes()
        if (selectedTypes.isEmpty()) {
            _statusMessage.value = "Please select at least one sensor"
            return
        }

        val nodeId = SensorDataRepository.watchNodeId.value
        if (nodeId == null) {
            _statusMessage.value = "Watch not connected"
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Start CSV exporter
                csvExporter = CsvExporter(context).also { exporter ->
                    exporter.startSession(SensorDataRepository.getSelectedSensors())
                    WearableDataListenerService.csvExporterRef = exporter
                }

                // Start recording in repository
                SensorDataRepository.startRecording()

                // Send start command to watch with selected sensor types
                val jsonArray = JSONArray()
                selectedTypes.forEach { jsonArray.put(it) }

                messageClient.sendMessage(
                    nodeId,
                    DataLayerPaths.START_COLLECTION,
                    jsonArray.toString().toByteArray(Charsets.UTF_8)
                ).await()

                _currentScreen.value = Screen.RECORDING
                _statusMessage.value = "Recording ${selectedTypes.size} sensors..."
                _savedFilePath.value = null

                Log.d(TAG, "Recording started for ${selectedTypes.size} sensors")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start recording", e)
                _statusMessage.value = "Failed to start: ${e.message}"
                SensorDataRepository.stopRecording()
            }
        }
    }

    fun stopRecording() {
        val nodeId = SensorDataRepository.watchNodeId.value

        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Send stop command to watch
                if (nodeId != null) {
                    messageClient.sendMessage(
                        nodeId,
                        DataLayerPaths.STOP_COLLECTION,
                        byteArrayOf()
                    ).await()
                }

                // Stop recording
                SensorDataRepository.stopRecording()

                // Stop CSV exporter and get path
                val path = csvExporter?.getSessionPath()
                csvExporter?.stopSession()
                WearableDataListenerService.csvExporterRef = null
                csvExporter = null

                _savedFilePath.value = path
                _currentScreen.value = Screen.SELECTION
                _statusMessage.value = "Recording saved!"

                Log.d(TAG, "Recording stopped. Saved to: $path")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to stop recording", e)
                _statusMessage.value = "Error stopping: ${e.message}"
            }
        }
    }

    fun refreshConnection() {
        connectToWatch()
    }

    override fun onCleared() {
        super.onCleared()
        if (SensorDataRepository.isRecording.value) {
            stopRecording()
        }
    }
}
