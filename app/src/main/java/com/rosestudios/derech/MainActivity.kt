package com.rosestudios.derech

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.rosestudios.derech.ui.DerechRoot
import com.rosestudios.derech.ui.MainViewModel
import com.rosestudios.derech.ui.Screen
import com.rosestudios.derech.ui.theme.DerechTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        vm.onPermission(r.values.any { it })
        if (r.values.none { it }) vm.message = "Without location the map can't show where you are"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DerechTheme(vm.themeMode, vm.dynamicColor) { DerechRoot(vm) }
        }
        if (hasLocation()) vm.onPermission(true)
        else askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        if (hasLocation()) vm.tracker.start(fast = true)
    }

    override fun onStop() {
        super.onStop()
        // Save battery when the app is in the background, unless you're navigating
        if (vm.screen != Screen.NAVIGATING) vm.tracker.stop()
    }

    private fun hasLocation() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** geo:51.5,-0.12?q=51.5,-0.12(Label)  or  geo:0,0?q=coffee+near+me */
    private fun handleIntent(i: Intent?) {
        val data: Uri = i?.data ?: return
        if (data.scheme != "geo") return
        runCatching {
            val ssp = data.schemeSpecificPart ?: ""
            val coords = ssp.substringBefore('?').split(',')
            var lat = coords.getOrNull(0)?.toDoubleOrNull() ?: 0.0
            var lon = coords.getOrNull(1)?.toDoubleOrNull() ?: 0.0
            val q = ssp.substringAfter("q=", "").substringBefore('&').let { Uri.decode(it) }
            var label: String? = null
            val m = Regex("""^\s*(-?\d+(\.\d+)?)\s*,\s*(-?\d+(\.\d+)?)\s*(\((.*)\))?""").find(q)
            if (m != null) {
                lat = m.groupValues[1].toDouble(); lon = m.groupValues[3].toDouble()
                label = m.groupValues[6].ifBlank { null }
            }
            vm.openGeo(lat, lon, label, if (m == null) q else "")
        }
    }
}
