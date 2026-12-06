package com.rosestudios.derech.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosestudios.derech.data.Emergency
import com.rosestudios.derech.data.Format
import com.rosestudios.derech.data.Place
import com.rosestudios.derech.ui.theme.GColors

/**
 * Everything someone on the phone to the emergency services needs: exact position (works with no
 * signal), the nearest address, and the nearest hospital (saved while online for later).
 */
@Composable
fun EmergencyScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val f = vm.fix
    val country = runCatching {
        (ctx.getSystemService(android.content.Context.TELEPHONY_SERVICE) as android.telephony.TelephonyManager).networkCountryIso
    }.getOrNull()?.ifBlank { null } ?: java.util.Locale.getDefault().country
    val number = Emergency.number(country)

    Surface(color = cs.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Text("Emergency info", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (vm.emergencyLoading) CircularProgressIndicator(Modifier.size(18.dp).padding(end = 4.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
            }

            // Call button
            Surface(onClick = { open(ctx, "tel:$number") }, shape = RoundedCornerShape(16.dp), color = GColors.TrafficRed, contentColor = Color.White,
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(64.dp)) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Call, null, modifier = Modifier.size(26.dp)); Spacer(Modifier.width(10.dp))
                    Text("Call $number", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text("Opens the phone app with the number ready. You press call.", style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))

            // Where you are
            Card(title = "Your location", icon = Icons.Filled.MyLocation) {
                if (f == null) Text("Waiting for GPS… go outside or near a window if you can.", style = MaterialTheme.typography.bodyLarge)
                else {
                    Text("%.6f, %.6f".format(f.geo.lat, f.geo.lon), fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    Text(Emergency.dms(f.geo), style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                    Text("Plus code: ${Emergency.plusCode(f.geo)}", style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                    Text("Accurate to about ${Format.distance(f.accuracyM.toDouble(), vm.miles)}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionPill("Text location", Icons.Filled.Sms, filled = true) {
                            val body = "My location: ${"%.6f, %.6f".format(f.geo.lat, f.geo.lon)} (${Emergency.plusCode(f.geo)}) " +
                                "https://www.openstreetmap.org/?mlat=${f.geo.lat}&mlon=${f.geo.lon}#map=18/${f.geo.lat}/${f.geo.lon}" +
                                (if (vm.emergencyAddress.isNotBlank()) " Near: ${vm.emergencyAddress}" else "")
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", body)) }
                        }
                        ActionPill("Copy", Icons.Filled.ContentCopy, filled = false) {
                            val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("Location", "%.6f, %.6f".format(f.geo.lat, f.geo.lon)))
                            vm.message = "Coordinates copied"
                        }
                    }
                }
            }

            Card(title = "Nearest address", icon = Icons.Filled.Place) {
                Text(vm.emergencyAddress.ifBlank { "Not known yet (needs a connection once)" }, style = MaterialTheme.typography.bodyLarge)
            }

            Card(title = "Nearest hospital", icon = Icons.Filled.LocalHospital) {
                val h = vm.emergencyHospital
                if (h == null) Text("Not known yet. Hospitals near you are saved the first time the app is online.", style = MaterialTheme.typography.bodyLarge)
                else {
                    Text(h.name, style = MaterialTheme.typography.titleMedium)
                    val d = f?.geo?.distanceTo(h.geo)
                    Text(listOfNotNull(if (h.emergency) "Emergency department" else null, d?.let { Format.distance(it, vm.miles) + " away" }).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionPill("Directions", Icons.Filled.Directions, filled = true) { vm.directionsTo(Place(h.name, h.geo, category = "Hospital", phone = h.phone)) }
                        if (h.phone.isNotBlank()) ActionPill("Call", Icons.Filled.Call, filled = false) { open(ctx, "tel:${h.phone.replace(" ", "")}") }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Card(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                Icon(icon, null, tint = GColors.TrafficRed, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            content()
        }
    }
}
