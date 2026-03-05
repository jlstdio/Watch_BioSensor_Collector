package jl.personal.watch_biosensor_collector.data

import android.content.Context
import android.os.Environment
import android.util.Log
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CsvExporter(private val context: Context) {

    companion object {
        private const val TAG = "CsvExporter"
    }

    private val writers = mutableMapOf<Int, BufferedWriter>()
    private val files = mutableMapOf<Int, File>()
    private var sessionDir: File? = null

    fun startSession(selectedSensors: List<SensorInfoModel>) {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val baseDir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS),
            "BioSensor"
        )
        sessionDir = File(baseDir, "session_$timestamp").also { it.mkdirs() }

        selectedSensors.forEach { sensor ->
            val safeName = sensor.name.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            val file = File(sessionDir, "${safeName}_type${sensor.type}.csv")
            files[sensor.type] = file

            val writer = BufferedWriter(FileWriter(file, true))
            writers[sensor.type] = writer

            // Write header with generic value columns
            writer.write("timestamp_ns,timestamp_ms,accuracy")
            for (i in 0 until 16) {
                writer.write(",value_$i")
            }
            writer.newLine()
            writer.flush()

            Log.d(TAG, "Created CSV: ${file.absolutePath}")
        }

        // Write session info
        val infoFile = File(sessionDir, "session_info.txt")
        infoFile.writeText(buildString {
            appendLine("Session: $timestamp")
            appendLine("Start Time: ${Date()}")
            appendLine("Selected Sensors (${selectedSensors.size}):")
            selectedSensors.forEach { sensor ->
                appendLine("  - ${sensor.name} (type=${sensor.type}, vendor=${sensor.vendor})")
                appendLine("    Range: ${sensor.maxRange}, Resolution: ${sensor.resolution}")
                appendLine("    Min Delay: ${sensor.minDelay}μs, Max Delay: ${sensor.maxDelay}μs")
            }
        })
    }

    fun writeData(sensorType: Int, dataPoint: SensorDataPoint) {
        val writer = writers[sensorType] ?: return
        try {
            val timestampMs = dataPoint.timestampNanos / 1_000_000
            writer.write("${dataPoint.timestampNanos},$timestampMs,${dataPoint.accuracy}")
            for (i in 0 until 16) {
                writer.write(",")
                if (i < dataPoint.values.size) {
                    writer.write(dataPoint.values[i].toString())
                }
            }
            writer.newLine()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to write CSV data for sensor $sensorType", e)
        }
    }

    fun flush() {
        writers.values.forEach { writer ->
            try {
                writer.flush()
            } catch (e: Exception) {
                // ignore flush errors
            }
        }
    }

    fun stopSession() {
        writers.values.forEach { writer ->
            try {
                writer.flush()
                writer.close()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to close writer", e)
            }
        }
        writers.clear()
        files.clear()
        Log.d(TAG, "Session stopped. Files saved in: ${sessionDir?.absolutePath}")
    }

    fun getSessionPath(): String {
        return sessionDir?.absolutePath ?: "N/A"
    }
}
