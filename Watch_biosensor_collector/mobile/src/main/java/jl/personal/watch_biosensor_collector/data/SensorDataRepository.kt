package jl.personal.watch_biosensor_collector.data

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SensorInfoModel(
    val type: Int,
    val name: String,
    val vendor: String,
    val stringType: String,
    val maxRange: Float,
    val resolution: Float,
    val minDelay: Int,
    val maxDelay: Int,
    val reportingMode: Int = 0,
    var isSelected: Boolean = false
) {
    /** One-shot or special-trigger sensor (e.g., Wrist Tilt, Significant Motion) */
    val isEventBased: Boolean
        get() = reportingMode == 2 || reportingMode == 3
}

data class SensorDataPoint(
    val timestampNanos: Long,
    val accuracy: Int,
    val values: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SensorDataPoint) return false
        return timestampNanos == other.timestampNanos && values.contentEquals(other.values)
    }

    override fun hashCode(): Int {
        var result = timestampNanos.hashCode()
        result = 31 * result + values.contentHashCode()
        return result
    }
}

object SensorDataRepository {
    private const val TAG = "SensorDataRepo"
    private const val MAX_CHART_POINTS = 500

    // Available sensors from watch
    private val _availableSensors = MutableStateFlow<List<SensorInfoModel>>(emptyList())
    val availableSensors: StateFlow<List<SensorInfoModel>> = _availableSensors.asStateFlow()

    // Connection state
    private val _isWatchConnected = MutableStateFlow(false)
    val isWatchConnected: StateFlow<Boolean> = _isWatchConnected.asStateFlow()

    // Recording state
    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    // Connected watch node info
    private val _watchNodeId = MutableStateFlow<String?>(null)
    val watchNodeId: StateFlow<String?> = _watchNodeId.asStateFlow()

    private val _watchNodeName = MutableStateFlow("Not connected")
    val watchNodeName: StateFlow<String> = _watchNodeName.asStateFlow()

    // Sensor chart data: sensorType -> ring buffer of data points
    private val chartDataMap = mutableMapOf<Int, MutableList<SensorDataPoint>>()

    // Trigger for chart updates (incremented on each data batch)
    private val _chartUpdateTrigger = MutableStateFlow(0L)
    val chartUpdateTrigger: StateFlow<Long> = _chartUpdateTrigger.asStateFlow()

    // Recording start time
    var recordingStartTimeMs: Long = 0L
        private set

    fun updateWatchConnection(nodeId: String?, nodeName: String?) {
        _watchNodeId.value = nodeId
        _watchNodeName.value = nodeName ?: "Not connected"
        _isWatchConnected.value = nodeId != null
    }

    fun updateSensorList(sensors: List<SensorInfoModel>) {
        _availableSensors.value = sensors
        Log.d(TAG, "Updated sensor list: ${sensors.size} sensors")
    }

    fun toggleSensorSelection(sensorType: Int) {
        _availableSensors.value = _availableSensors.value.map { sensor ->
            if (sensor.type == sensorType) sensor.copy(isSelected = !sensor.isSelected)
            else sensor
        }
    }

    fun selectAllSensors() {
        _availableSensors.value = _availableSensors.value.map { it.copy(isSelected = true) }
    }

    fun deselectAllSensors() {
        _availableSensors.value = _availableSensors.value.map { it.copy(isSelected = false) }
    }

    fun getSelectedSensorTypes(): List<Int> {
        return _availableSensors.value.filter { it.isSelected }.map { it.type }
    }

    fun getSelectedSensors(): List<SensorInfoModel> {
        return _availableSensors.value.filter { it.isSelected }
    }

    fun startRecording() {
        chartDataMap.clear()
        recordingStartTimeMs = System.currentTimeMillis()
        _isRecording.value = true
    }

    fun stopRecording() {
        _isRecording.value = false
    }

    fun addSensorData(sensorType: Int, dataPoint: SensorDataPoint) {
        synchronized(chartDataMap) {
            val buffer = chartDataMap.getOrPut(sensorType) { mutableListOf() }
            buffer.add(dataPoint)
            if (buffer.size > MAX_CHART_POINTS) {
                buffer.removeAt(0)
            }
        }
    }

    fun notifyChartUpdate() {
        _chartUpdateTrigger.value++
    }

    fun getChartData(sensorType: Int): List<SensorDataPoint> {
        synchronized(chartDataMap) {
            return chartDataMap[sensorType]?.toList() ?: emptyList()
        }
    }

    fun getSensorName(sensorType: Int): String {
        return _availableSensors.value.find { it.type == sensorType }?.name ?: "Unknown ($sensorType)"
    }

    fun reset() {
        chartDataMap.clear()
        _isRecording.value = false
        _chartUpdateTrigger.value = 0
    }
}
