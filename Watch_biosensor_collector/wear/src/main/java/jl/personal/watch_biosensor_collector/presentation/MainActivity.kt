package jl.personal.watch_biosensor_collector.presentation

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.google.android.gms.wearable.Wearable
import jl.personal.watch_biosensor_collector.presentation.theme.Watch_biosensor_collectorTheme
import jl.personal.watch_biosensor_collector.sensor.SensorDiscovery
import jl.personal.watch_biosensor_collector.service.SensorCollectionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    companion object {
        const val TAG = "WearMainActivity"
    }

    // Critical: required for core sensor data collection
    private val criticalPermissions: Array<String>
        get() {
            val permissions = mutableListOf(
                Manifest.permission.BODY_SENSORS
            )
            // API 34+ (Wear OS 5+) requires granular health permissions for heart rate etc.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                permissions.add("android.permission.health.READ_HEART_RATE")
            }
            return permissions.toTypedArray()
        }

    // All permissions including optional ones
    private val allPermissions: Array<String>
        get() {
            val permissions = mutableListOf(
                Manifest.permission.BODY_SENSORS,
                Manifest.permission.ACTIVITY_RECOGNITION
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            // API 34+ (Wear OS 5+) requires granular health permissions
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                permissions.addAll(listOf(
                    "android.permission.health.READ_HEART_RATE",
                    "android.permission.health.READ_HEART_RATE_VARIABILITY",
                    "android.permission.health.READ_OXYGEN_SATURATION",
                    "android.permission.health.READ_SKIN_TEMPERATURE",
                    "android.permission.health.READ_RESTING_HEART_RATE"
                ))
            }
            return permissions.toTypedArray()
        }

    private var permissionsGranted = mutableStateOf(false)
    private var missingPermissionsList = mutableStateOf<List<String>>(emptyList())
    private var sensorCount = mutableIntStateOf(0)
    private var connectedNodeName = mutableStateOf("Not connected")
    private var isCollecting = mutableStateOf(false)
    private var hasRequestedOnce = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        updatePermissionStatus()

        // After system dialog, check if critical permissions are still denied
        val criticalStillDenied = criticalPermissions.any { permission ->
            ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED
        }
        if (criticalStillDenied) {
            // If shouldShowRationale is false after requesting, it means "Don't ask again" was chosen
            val permanentlyDenied = criticalPermissions.any { permission ->
                ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED
                        && !shouldShowRequestPermissionRationale(permission)
            }
            if (permanentlyDenied) {
                Log.d(TAG, "Critical permissions permanently denied, opening app settings")
                openAppSettings()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        checkPermissions()
        checkConnectedNodes()

        setContent {
            Watch_biosensor_collectorTheme {
                WatchStatusScreen()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionStatus()
        isCollecting.value = SensorCollectionService.isRunning.value
    }

    @Composable
    private fun WatchStatusScreen() {
        val granted by permissionsGranted
        val missing by missingPermissionsList
        val sensors by sensorCount
        val nodeName by connectedNodeName
        val collecting by isCollecting

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colors.background)
                .padding(20.dp)
                .clickable { if (!granted) checkPermissions() },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "BioSensor",
                style = MaterialTheme.typography.title3,
                color = MaterialTheme.colors.primary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "\uD83D\uDCF1 $nodeName",
                fontSize = 11.sp,
                color = MaterialTheme.colors.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Sensors: $sensors",
                fontSize = 11.sp,
                color = MaterialTheme.colors.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            
            if (!granted) {
                Text(
                    text = "⚠️ Permission Needed",
                    fontSize = 13.sp,
                    color = Color.Yellow,
                    textAlign = TextAlign.Center
                )
                missing.forEach { perm ->
                    Text(
                        text = perm.replace("android.permission.", ""),
                        fontSize = 9.sp,
                        color = Color.Gray
                    )
                }
                Text(
                    text = "(Tap to retry)",
                    fontSize = 10.sp,
                    color = MaterialTheme.colors.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            } else {
                Text(
                    text = if (collecting) "🔴 Recording..." else "✅ Ready",
                    fontSize = 14.sp,
                    color = if (collecting) Color.Red else Color.Green,
                    textAlign = TextAlign.Center
                )
                if (missing.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "⚠ ${missing.joinToString(", ") { it.substringAfterLast('.') }}",
                        fontSize = 8.sp,
                        color = Color.Gray,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    private fun checkPermissions() {
        updatePermissionStatus()
        val missing = allPermissions.filter { permission ->
            ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) return

        // If we already requested once and critical permissions are still denied,
        // the user likely chose "Don't ask again" → open app settings
        val criticalDenied = criticalPermissions.any { permission ->
            ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED
        }
        if (hasRequestedOnce && criticalDenied) {
            val shouldShowRationale = criticalPermissions.any { shouldShowRequestPermissionRationale(it) }
            if (!shouldShowRationale) {
                Log.d(TAG, "Permissions permanently denied, opening app settings")
                openAppSettings()
                return
            }
        }

        Log.d(TAG, "Requesting permissions: ${missing.joinToString()}")
        hasRequestedOnce = true
        permissionLauncher.launch(missing.toTypedArray())
    }

    private fun openAppSettings() {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open app settings", e)
        }
    }

    private fun updatePermissionStatus(): Boolean {
        val missingCritical = criticalPermissions.filter { permission ->
            ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED
        }
        val missingAll = allPermissions.filter { permission ->
            ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED
        }
        
        missingPermissionsList.value = missingAll
        
        // Gate UI on critical permissions (BODY_SENSORS) only
        val criticalGranted = missingCritical.isEmpty()
        permissionsGranted.value = criticalGranted
        
        if (criticalGranted) {
            discoverSensors()
        }
        
        Log.d(TAG, "Critical granted: $criticalGranted, Missing: ${missingAll.joinToString()}")
        return missingAll.isEmpty()
    }

    private fun discoverSensors() {
        val discovery = SensorDiscovery(this)
        val sensors = discovery.discoverAllSensors()
        sensorCount.intValue = sensors.size
    }

    private fun checkConnectedNodes() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val nodes = Wearable.getNodeClient(this@MainActivity).connectedNodes.await()
                val node = nodes.firstOrNull()
                withContext(Dispatchers.Main) {
                    connectedNodeName.value = node?.displayName ?: "Not connected"
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to check connected nodes", e)
            }
        }
    }
}