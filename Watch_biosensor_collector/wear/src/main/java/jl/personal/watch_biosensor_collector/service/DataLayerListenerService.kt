package jl.personal.watch_biosensor_collector.service

import android.content.Intent
import android.util.Log
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import jl.personal.watch_biosensor_collector.common.DataLayerPaths
import jl.personal.watch_biosensor_collector.sensor.SensorDiscovery
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DataLayerListenerService : WearableListenerService() {

    companion object {
        const val TAG = "DataLayerListener"
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onMessageReceived(messageEvent: MessageEvent) {
        Log.d(TAG, "Message received: ${messageEvent.path} from ${messageEvent.sourceNodeId}")

        when (messageEvent.path) {
            DataLayerPaths.SENSOR_LIST_REQUEST -> {
                handleSensorListRequest(messageEvent.sourceNodeId)
            }
            DataLayerPaths.START_COLLECTION -> {
                handleStartCollection(messageEvent)
            }
            DataLayerPaths.STOP_COLLECTION -> {
                handleStopCollection()
            }
        }
    }

    private fun handleSensorListRequest(sourceNodeId: String) {
        serviceScope.launch {
            try {
                val discovery = SensorDiscovery(this@DataLayerListenerService)
                val sensors = discovery.discoverAllSensors()
                val json = SensorDiscovery.sensorsToJson(sensors)

                Log.d(TAG, "Sending sensor list: ${sensors.size} sensors to $sourceNodeId")

                Wearable.getMessageClient(this@DataLayerListenerService)
                    .sendMessage(sourceNodeId, DataLayerPaths.SENSOR_LIST, json.toByteArray(Charsets.UTF_8))
            } catch (e: Exception) {
                Log.e(TAG, "Failed to send sensor list", e)
            }
        }
    }

    private fun handleStartCollection(messageEvent: MessageEvent) {
        val json = String(messageEvent.data, Charsets.UTF_8)
        val sensorTypes = SensorDiscovery.jsonToSensorTypes(json)

        Log.d(TAG, "Start collection request for ${sensorTypes.size} sensors: $sensorTypes")

        val intent = Intent(this, SensorCollectionService::class.java).apply {
            putExtra(SensorCollectionService.EXTRA_SENSOR_TYPES, sensorTypes.toIntArray())
            putExtra(SensorCollectionService.EXTRA_NODE_ID, messageEvent.sourceNodeId)
        }
        startForegroundService(intent)
    }

    private fun handleStopCollection() {
        Log.d(TAG, "Stop collection request received")
        val intent = Intent(this, SensorCollectionService::class.java)
        stopService(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}
