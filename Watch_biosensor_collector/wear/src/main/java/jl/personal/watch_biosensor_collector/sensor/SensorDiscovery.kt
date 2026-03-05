package jl.personal.watch_biosensor_collector.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import org.json.JSONArray
import org.json.JSONObject

data class SensorInfo(
    val type: Int,
    val name: String,
    val vendor: String,
    val stringType: String,
    val maxRange: Float,
    val resolution: Float,
    val minDelay: Int,
    val maxDelay: Int,
    val reportingMode: Int = 0
)

class SensorDiscovery(private val context: Context) {

    val sensorManager: SensorManager by lazy {
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    }

    fun discoverAllSensors(): List<SensorInfo> {
        return sensorManager.getSensorList(Sensor.TYPE_ALL).map { sensor ->
            SensorInfo(
                type = sensor.type,
                name = sensor.name,
                vendor = sensor.vendor,
                stringType = sensor.stringType,
                maxRange = sensor.maximumRange,
                resolution = sensor.resolution,
                minDelay = sensor.minDelay,
                maxDelay = sensor.maxDelay,
                reportingMode = sensor.reportingMode
            )
        }.distinctBy { it.type }
    }

    fun getSensor(type: Int): Sensor? {
        return sensorManager.getDefaultSensor(type)
    }

    companion object {
        fun sensorsToJson(sensors: List<SensorInfo>): String {
            val jsonArray = JSONArray()
            sensors.forEach { sensor ->
                val obj = JSONObject().apply {
                    put("type", sensor.type)
                    put("name", sensor.name)
                    put("vendor", sensor.vendor)
                    put("stringType", sensor.stringType)
                    put("maxRange", sensor.maxRange.toDouble())
                    put("resolution", sensor.resolution.toDouble())
                    put("minDelay", sensor.minDelay)
                    put("maxDelay", sensor.maxDelay)
                    put("reportingMode", sensor.reportingMode)
                }
                jsonArray.put(obj)
            }
            return jsonArray.toString()
        }

        fun jsonToSensorTypes(json: String): List<Int> {
            val jsonArray = JSONArray(json)
            return (0 until jsonArray.length()).map { jsonArray.getInt(it) }
        }
    }
}
