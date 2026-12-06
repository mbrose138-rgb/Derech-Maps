package com.rosestudios.derech.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material.icons.filled.ScreenLockPortrait
import androidx.compose.material.icons.filled.SquareFoot
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.AddRoad
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.rosestudios.derech.BuildConfig
import com.rosestudios.derech.data.AppMode
import com.rosestudios.derech.data.MapDarkMode
import com.rosestudios.derech.data.ThemeMode

/** Settings split into clear pages-in-one: General, Map, Navigation, Traffic, About. */
@Composable
fun SettingsScreen(vm: MainViewModel, systemDark: Boolean, bottomPad: androidx.compose.ui.unit.Dp) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.background, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.statusBarsPadding(), contentPadding = PaddingValues(bottom = bottomPad + 16.dp)) {
            item { Text("Settings", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)) }

            item { SectionTitle("General") }
            item {
                ChoiceRow(Icons.Filled.LightMode, "App theme", ThemeMode.entries.map { it.label }, vm.themeMode.ordinal) {
                    vm.setTheme(ThemeMode.entries[it]); vm.updateMapDark(systemDark)
                }
            }
            if (android.os.Build.VERSION.SDK_INT >= 31) item { SwitchRow(Icons.Filled.Palette, "Material You colours", "Use your wallpaper colours, like Shir Player", vm.dynamicColor) { vm.setDynamic(it) } }
            item { SwitchRow(Icons.Filled.SquareFoot, "Miles", if (vm.miles) "Distances in miles and feet" else "Distances in kilometres and metres", vm.miles) { vm.setMilesPref(it) } }
            item {
                ChoiceRow(Icons.AutoMirrored.Filled.DirectionsWalk, "Start in", listOf("Walking mode", "Driving mode"), vm.mode.ordinal) {
                    vm.setAppMode(AppMode.entries[it])
                }
            }

            item { SectionTitle("Map") }
            item {
                ChoiceRow(Icons.Filled.DarkMode, "Map colours", MapDarkMode.entries.map { it.label }, vm.mapDarkMode.ordinal) {
                    vm.setMapDark(MapDarkMode.entries[it]); vm.updateMapDark(systemDark)
                }
            }
            item { SwitchRow(Icons.Filled.Map, "3D buildings", "Show buildings in 3D when the map is tilted", vm.buildings3d) { vm.set3d(it) } }

            item { SectionTitle("Navigation") }
            item { SwitchRow(Icons.Filled.DirectionsCar, "Voice when driving", "Spoken turn-by-turn directions", vm.voice) { vm.setVoicePref(it) } }
            item { SwitchRow(Icons.Filled.RecordVoiceOver, "Voice when walking", "Short spoken prompts on walks", vm.walkingVoice) { vm.setWalkingVoicePref(it) } }
            item { SwitchRow(Icons.Filled.ScreenLockPortrait, "Keep screen on", "While navigating", vm.keepScreenOn) { vm.setKeepScreenOnPref(it) } }
            item { SwitchRow(Icons.Filled.AddRoad, "Avoid motorways", null, vm.avoidMotorways) { vm.setAvoidMotorwaysPref(it) } }
            item { SwitchRow(Icons.Filled.Paid, "Avoid tolls", null, vm.avoidTolls) { vm.setAvoidTollsPref(it) } }
            item { SwitchRow(Icons.Filled.DirectionsBoat, "Avoid ferries", null, vm.avoidFerries) { vm.setAvoidFerriesPref(it) } }

            item { SectionTitle("Live traffic") }
            item { SwitchRow(Icons.Filled.Traffic, "Traffic in driving mode", "Green, orange and red roads from TomTom", vm.trafficDriving) { on ->
                if (vm.mode == AppMode.DRIVING) vm.setTraffic(on) else vm.setTrafficFor(AppMode.DRIVING, on) } }
            item { SwitchRow(Icons.Filled.Traffic, "Traffic in walking mode", null, vm.trafficWalking) { on ->
                if (vm.mode == AppMode.WALKING) vm.setTraffic(on) else vm.setTrafficFor(AppMode.WALKING, on) } }
            item { TomTomKeyRow(vm) }

            item { SectionTitle("About") }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Filled.Info, null, tint = cs.primary, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(20.dp))
                    Column {
                        Text("Derech ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge)
                        Text("by RoseStudios", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Map data © OpenStreetMap contributors. Map tiles: OpenFreeMap. Search: Photon by Komoot. " +
                                "Places: Overpass API. Routes: Valhalla (FOSSGIS). Live traffic: TomTom. Hiking trails: Waymarked Trails. " +
                                "Public transport: Transitous (transitous.org/sources). Map engine: MapLibre.",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                        )
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        TextButton(onClick = { open(ctx, "https://transitous.org/sources/") }) { Text("Public transport data sources") }
                    }
                }
            }
        }
    }
}

@Composable
private fun TomTomKeyRow(vm: MainViewModel) {
    val cs = MaterialTheme.colorScheme
    var text by remember { mutableStateOf(vm.userTomtomKey) }
    val builtIn = BuildConfig.TOMTOM_API_KEY.isNotBlank()
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Key, null, tint = cs.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Text("TomTom API key", style = MaterialTheme.typography.bodyLarge)
                Text(
                    when {
                        vm.userTomtomKey.isNotBlank() -> "Using the key you entered"
                        builtIn -> "Using the key built into this version"
                        else -> "Not set. Get a free key at developer.tomtom.com"
                    },
                    style = MaterialTheme.typography.bodySmall, color = if (vm.tomtomKey.isBlank()) cs.error else cs.onSurfaceVariant,
                )
            }
        }
        OutlinedTextField(
            value = text, onValueChange = { text = it }, singleLine = true, label = { Text("Paste key") },
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth().padding(start = 42.dp, top = 8.dp),
        )
        Row(Modifier.padding(start = 34.dp)) {
            TextButton(onClick = { vm.setTomtomKey(text); vm.message = if (text.isBlank()) "Key removed" else "Key saved" }) { Text("Save key") }
            if (vm.userTomtomKey.isNotBlank()) TextButton(onClick = { text = ""; vm.setTomtomKey(""); vm.message = "Key removed" }) { Text("Remove") }
        }
    }
}

@Composable
fun SwitchRow(icon: ImageVector, title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun ChoiceRow(icon: ImageVector, title: String, options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(options.getOrElse(selected) { "" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (open) options.forEachIndexed { i, o ->
            Row(Modifier.fillMaxWidth().clickable { onPick(i); open = false }.padding(start = 54.dp, end = 16.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = i == selected, onClick = { onPick(i); open = false })
                Text(o, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
