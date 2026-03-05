package jl.personal.watch_biosensor_collector.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import jl.personal.watch_biosensor_collector.common.DataLayerPaths
import jl.personal.watch_biosensor_collector.sensor.SensorDiscovery
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Collections

class SensorCollectionService : Service(), SensorEventListener {

    companion object {
        const val TAG = "SensorCollectionSvc"
        const val NOTIFICATION_ID = 1001
        const val CHANNEL_ID = "sensor_collection_channel"
        const val EXTRA_SENSOR_TYPES = "sensor_types"
        const val EXTRA_NODE_ID = "node_id"
        const val BATCH_INTERVAL_MS = 50L

        // Service state exposed to the UI
        private val _isRunning = MutableStateFlow(false)
        val isRunning = _isRunning.asStateFlow()

        private val _activeSensorCount = MutableStateFlow(0)
        val activeSensorCount = _activeSensorCount.asStateFlow()
    }

    private lateinit var sensorDiscovery: SensorDiscovery
    private lateinit var messageClient: MessageClient
    private var wakeLock: PowerManager.WakeLock? = null
    private var targetNodeId: String = ""

    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val dataBuffer = Collections.synchronizedList(mutableListOf<String>())
    private var batchJob: Job? = null
    private val registeredSensors = mutableListOf<Sensor>()

    override fun onCreate() {
        super.onCreate()
        sensorDiscovery = SensorDiscovery(this)
        messageClient = Wearable.getMessageClient(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Stop any existing collection if restarted
        if (_isRunning.value) {
            stopCollection()
        }

        val sensorTypes = intent?.getIntArrayExtra(EXTRA_SENSOR_TYPES) ?: intArrayOf()
        targetNodeId = intent?.getStringExtra(EXTRA_NODE_ID) ?: ""

        if (sensorTypes.isEmpty() || targetNodeId.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = createNotification(sensorTypes.size)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        acquireWakeLock()
        startSensorCollection(sensorTypes.toList())
        startBatchSending()

        _isRunning.value = true
        Log.d(TAG, "Started collecting ${sensorTypes.size} sensors for node $targetNodeId")
        return START_NOT_STICKY
    }

    private fun startSensorCollection(sensorTypes: List<Int>) {
        val sensorManager = sensorDiscovery.sensorManager
        registeredSensors.clear() // Clear previous sensors
        sensorTypes.forEach { type ->
            val sensor = sensorDiscovery.getSensor(type)
            if (sensor != null) {
                try {
                    sensorManager.registerListener(
                        this,
                        sensor,
                        SensorManager.SENSOR_DELAY_FASTEST
                    )
                    registeredSensors.add(sensor)
                    Log.d(TAG, "Registered sensor: ${sensor.name} (type=$type, minDelay=${sensor.minDelay}μs)")
                } catch (e: SecurityException) {
                    Log.w(TAG, "SecurityException for sensor ${sensor.name} (type=$type), retrying with SENSOR_DELAY_GAME", e)
                    try {
                        sensorManager.registerListener(
                            this,
                            sensor,
                            SensorManager.SENSOR_DELAY_GAME
                        )
                        registeredSensors.add(sensor)
                        Log.d(TAG, "Registered sensor with DELAY_GAME: ${sensor.name} (type=$type)")
                    } catch (e2: Exception) {
                        Log.e(TAG, "Failed to register sensor ${sensor.name} even with DELAY_GAME", e2)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to register sensor ${sensor.name} (type=$type)", e)
                }
            } else {
                Log.w(TAG, "Sensor type $type not available")
            }
        }
        _activeSensorCount.value = registeredSensors.size
    }

    private fun startBatchSending() {
        batchJob = serviceScope.launch {
            while (isActive) {
                delay(BATCH_INTERVAL_MS)
                val batch: List<String>
                synchronized(dataBuffer) {
                    batch = dataBuffer.toList()
                    dataBuffer.clear()
                }
                if (batch.isNotEmpty() && targetNodeId.isNotEmpty()) {
                    val data = batch.joinToString("\n").toByteArray(Charsets.UTF_8)
                    try {
                        messageClient.sendMessage(targetNodeId, DataLayerPaths.SENSOR_DATA, data)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to send batch (${batch.size} entries)", e)
                    }
                }
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val line = buildString {
            append(event.sensor.type)
            append('|')
            append(event.timestamp)
            append('|')
            append(event.accuracy)
            append('|')
            append(event.values.size)
            append('|')
            event.values.forEachIndexed { index, value ->
                if (index > 0) append(',')
                append(value)
            }
        }
        dataBuffer.add(line)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // Not needed for data collection
    }

    override fun onDestroy() {
        super.onDestroy()
        stopCollection()
        serviceScope.cancel()
        Log.d(TAG, "Service destroyed")
    }

    private fun stopCollection() {
        _isRunning.value = false
        _activeSensorCount.value = 0
        batchJob?.cancel()
        dataBuffer.clear()

        val sensorManager = sensorDiscovery.sensorManager
        sensorManager.unregisterListener(this)
        registeredSensors.clear()

        releaseWakeLock()
        Log.d(TAG, "Collection stopped, all sensors unregistered")
    }


    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Sensor Collection",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Active while collecting bio sensor data"
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun createNotification(sensorCount: Int): Notification {
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Bio Sensor Collection")
            .setContentText("Collecting data from $sensorCount sensors")
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setOngoing(true)
            .build()
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "BioSensorCollector::SensorCollection"
        ).apply {
            acquire(4 * 60 * 60 * 1000L) // 4 hours max
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
        wakeLock = null
    }
}
