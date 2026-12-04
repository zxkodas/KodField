package app.kod.field.map

import app.kod.field.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

// The map comes to iPhone in M8; until then the Jobs screen has no map view.
actual val mapsAvailable: Boolean = false

@Composable
actual fun JobsMap(pins: List<MapPin>, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(Res.string.map_ios_later)) }
}

@Composable
actual fun PinPicker(start: LatLng?, onPick: (LatLng) -> Unit, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(Res.string.map_ios_later)) }
}

actual suspend fun geocode(address: String): LatLng? = null
