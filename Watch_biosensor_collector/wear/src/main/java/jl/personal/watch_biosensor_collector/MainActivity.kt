package jl.personal.watch_biosensor_collector

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.MaterialTheme
import jl.personal.watch_biosensor_collector.service.SensorCollectionService

class MainActivity : ComponentActivity() {

    private var permissionState by mutableStateOf(false)

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            permissionState = isGranted
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updatePermissionStatus()

        setContent {
            MaterialTheme {
                val isServiceRunning by SensorCollectionService.isRunning.collectAsState()
                val activeSensorCount by SensorCollectionService.activeSensorCount.collectAsState()

                StatusScreen(
                    isPermissionGranted = permissionState,
                    isServiceRunning = isServiceRunning,
                    activeSensorCount = activeSensorCount,
                    onRequestPermission = {
                        permissionLauncher.launch(Manifest.permission.BODY_SENSORS)
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionStatus()
    }

    private fun updatePermissionStatus() {
        permissionState = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.BODY_SENSORS
        ) == PackageManager.PERMISSION_GRANTED
    }
}

@Composable
fun StatusScreen(
    isPermissionGranted: Boolean,
    isServiceRunning: Boolean,
    activeSensorCount: Int,
    onRequestPermission: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "Watch Collector Status",
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp
        )
        Spacer(modifier = Modifier.height(16.dp))

        // Permission Status
        StatusRow(
            label = "BODY_SENSORS Permission:",
            value = if (isPermissionGranted) "GRANTED" else "DENIED",
            valueColor = if (isPermissionGranted) Color.Green else Color.Red
        )

        // Service Status
        StatusRow(
            label = "Recording Status:",
            value = if (isServiceRunning) "RECORDING" else "IDLE",
            valueColor = if (isServiceRunning) Color.Green else Color.White
        )

        // Active Sensor Count
        StatusRow(
            label = "Active Sensors:",
            value = activeSensorCount.toString(),
            valueColor = if (activeSensorCount > 0) Color.Green else Color.White
        )

        Spacer(modifier = Modifier.height(20.dp))

        if (!isPermissionGranted) {
            Text(
                "HR and other sensors require BODY_SENSORS permission.",
                textAlign = TextAlign.Center,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onRequestPermission) {
                Text("Request Permission")
            }
        }
    }
}

@Composable
fun StatusRow(label: String, value: String, valueColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 14.sp, color = Color.LightGray)
        Text(
            value,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
        Spacer(modifier = Modifier.height(10.dp))
    }
}
