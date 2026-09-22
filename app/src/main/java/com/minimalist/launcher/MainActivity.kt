package com.minimalist.launcher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.minimalist.launcher.ui.LauncherRoot
import com.minimalist.launcher.ui.LauncherTheme
import com.minimalist.launcher.ui.LauncherViewModel

class MainActivity : FragmentActivity() {

    private val viewModel: LauncherViewModel by viewModels()

    private val sensorManager by lazy {
        getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }
    private var accelSensor: Sensor? = null
    private var lastShakeAt = 0L
    private var lastResumeRefreshAt = 0L

    // The Activity Result API generates random 32-bit request codes, but
    // FragmentActivity (required for the biometric prompt) rejects anything
    // above the lower 16 bits — every permission/result launcher in the app
    // crashed with "Can only use lower 16 bits for requestCode". So all of
    // them route through this relay, which owns small controlled codes.
    private val pendingActivityResults = mutableMapOf<Int, (Int, Intent?) -> Unit>()
    private val pendingPermissionResults = mutableMapOf<Int, (Boolean) -> Unit>()
    private var nextRelayCode = 1000

    // The maps above belong to one Activity instance, but Android redelivers
    // results to the *recreated* Activity after rotation/process death — where
    // the registered callback is gone. Observers (Settings widget flow, Focus
    // start flow) clear their rememberSaveable pending flags on this tick
    // instead of staying stuck forever.
    private val _droppedRelayResults = kotlinx.coroutines.flow.MutableStateFlow(0)
    val droppedRelayResults: kotlinx.coroutines.flow.StateFlow<Int> = _droppedRelayResults

    private fun takeRelayCode(): Int {
        val code = nextRelayCode++
        if (nextRelayCode > 60000) nextRelayCode = 1000
        return code
    }

    fun launchForResult(intent: Intent, onResult: (resultCode: Int, data: Intent?) -> Unit) {
        val code = takeRelayCode()
        pendingActivityResults[code] = onResult
        try {
            startActivityForResult(intent, code)
        } catch (_: Exception) {
            pendingActivityResults.remove(code)
            onResult(Activity.RESULT_CANCELED, null)
        } catch (_: Error) {
            pendingActivityResults.remove(code)
            onResult(Activity.RESULT_CANCELED, null)
        }
    }

    fun requestAppPermission(permission: String, onResult: (granted: Boolean) -> Unit) {
        val code = takeRelayCode()
        pendingPermissionResults[code] = onResult
        try {
            // Framework call (not ActivityCompat): no 16-bit re-validation, our
            // small code passes FragmentActivity's check either way.
            requestPermissions(arrayOf(permission), code)
        } catch (_: Exception) {
            pendingPermissionResults.remove(code)
            onResult(false)
        } catch (_: Error) {
            pendingPermissionResults.remove(code)
            onResult(false)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        try {
            val callback = pendingActivityResults.remove(requestCode)
            if (callback != null) callback(resultCode, data)
            else _droppedRelayResults.value += 1
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        try {
            val granted = grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            val callback = pendingPermissionResults.remove(requestCode)
            if (callback != null) callback(granted)
            else _droppedRelayResults.value += 1
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == Intent.ACTION_PACKAGE_ADDED ||
                action == Intent.ACTION_PACKAGE_REMOVED ||
                action == Intent.ACTION_PACKAGE_REPLACED ||
                action == Intent.ACTION_PACKAGE_CHANGED
            ) {
                viewModel.refreshApps()
            }
        }
    }

    private val shakeListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val values = event.values
            if (values.size < 3) return
            val x = values[0] / SensorManager.GRAVITY_EARTH
            val y = values[1] / SensorManager.GRAVITY_EARTH
            val z = values[2] / SensorManager.GRAVITY_EARTH
            val g = kotlin.math.sqrt(x * x + y * y + z * z)
            if (g > 2.7f) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastShakeAt > 800) {
                    lastShakeAt = now
                    viewModel.shuffleQuote()
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val contrastLevel by viewModel.contrastLevel.collectAsState()
            LauncherTheme(contrastLevel = contrastLevel) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    LauncherRoot(viewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            viewModel.setShowHidden(false)
            viewModel.openScreen(com.minimalist.launcher.ui.LauncherScreen.HOME)
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.startWidgetListening()
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
            // Android 14+ (targetSdk 34+) requires an explicit exported flag for
            // runtime receivers; without it registration throws and the app list
            // silently goes stale on newer devices.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(packageReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(packageReceiver, filter)
            }
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    }

    override fun onStop() {
        try { unregisterReceiver(packageReceiver) } catch (_: Exception) {} catch (_: Error) {}
        viewModel.stopWidgetListening()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // P0: lightweight refresh only; throttle to avoid double-refresh on rapid resume.
        val now = SystemClock.elapsedRealtime()
        if (now - lastResumeRefreshAt > 1500) {
            lastResumeRefreshAt = now
            viewModel.refreshApps()
        }
        try {
            accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            accelSensor?.let { sensorManager?.registerListener(shakeListener, it, SensorManager.SENSOR_DELAY_UI) }
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    }

    override fun onPause() {
        try {
            sensorManager?.unregisterListener(shakeListener)
        } catch (_: Exception) {
        } catch (_: Error) {
        }
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
    }
}
