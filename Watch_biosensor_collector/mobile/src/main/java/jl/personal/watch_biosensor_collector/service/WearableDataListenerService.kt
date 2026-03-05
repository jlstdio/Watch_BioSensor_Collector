package jl.personal.watch_biosensor_collector.service

import android.util.Log
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import jl.personal.watch_biosensor_collector.common.DataLayerPaths
import jl.personal.watch_biosensor_collector.data.CsvExporter
import jl.personal.watch_biosensor_collector.data.SensorDataPoint
import jl.personal.watch_biosensor_collector.data.SensorDataRepository
import jl.personal.watch_biosensor_collector.data.SensorInfoModel
import org.json.JSONArray

class WearableDataListenerService : WearableListenerService() {

    companion object {
        const val TAG = "WearableDataListener"

        // Reference to active CSV exporter (set by ViewModel when recording)
        var csvExporterRef: CsvExporter? = null
    }

    private var lastFlushTime = 0L

    override fun onMessageReceived(messageEvent: MessageEvent) {
        Log.d(TAG, "Message received: ${messageEvent.path} (${messageEvent.data.size} bytes)")

        when (messageEvent.path) {
            DataLayerPaths.SENSOR_LIST -> {
                handleSensorList(messageEvent)
            }
            DataLayerPaths.SENSOR_DATA -> {
                handleSensorData(messageEvent)
            }
        }
    }

    private fun handleSensorList(messageEvent: MessageEvent) {
        try {
            val json = String(messageEvent.data, Charsets.UTF_8)
            val jsonArray = JSONArray(json)
            val sensors = mutableListOf<SensorInfoModel>()

            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                sensors.add(
                    SensorInfoModel(
                        type = obj.getInt("type"),
                        name = obj.getString("name"),
                        vendor = obj.getString("vendor"),
                        stringType = obj.getString("stringType"),
                        maxRange = obj.getDouble("maxRange").toFloat(),
                        resolution = obj.getDouble("resolution").toFloat(),
                        minDelay = obj.getInt("minDelay"),
                        maxDelay = obj.getInt("maxDelay"),
                        reportingMode = obj.optInt("reportingMode", 0)
                    )
                )
            }

            SensorDataRepository.updateSensorList(sensors)
            Log.d(TAG, "Received ${sensors.size} sensors from watch")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse sensor list", e)
        }
    }

    private fun handleSensorData(messageEvent: MessageEvent) {
        try {
            val data = String(messageEvent.data, Charsets.UTF_8)
            val lines = data.split("\n")

            for (line in lines) {
                if (line.isBlank()) continue
                val parts = line.split("|")
                if (parts.size < 5) continue

                val sensorType = parts[0].toIntOrNull() ?: continue
                val timestamp = parts[1].toLongOrNull() ?: continue
                val accuracy = parts[2].toIntOrNull() ?: 0
                @Suppress("UNUSED_VARIABLE")
                val valueCount = parts[3].toIntOrNull() ?: continue
                val values = parts[4].split(",").mapNotNull { it.toFloatOrNull() }.toFloatArray()

                val dataPoint = SensorDataPoint(
                    timestampNanos = timestamp,
                    accuracy = accuracy,
                    values = values
                )

                SensorDataRepository.addSensorData(sensorType, dataPoint)

                // Write to CSV if recording
                if (SensorDataRepository.isRecording.value) {
                    csvExporterRef?.writeData(sensorType, dataPoint)
                }
            }

            // Flush CSV periodically (every second, not every batch)
            val now = System.currentTimeMillis()
            if (SensorDataRepository.isRecording.value && now - lastFlushTime > 1000) {
                csvExporterRef?.flush()
                lastFlushTime = now
            }

            // Notify chart update
            SensorDataRepository.notifyChartUpdate()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse sensor data", e)
        }
    }
}
