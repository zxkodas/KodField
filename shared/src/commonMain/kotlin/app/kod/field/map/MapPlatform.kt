package app.kod.field.map

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** False where the map isn't built yet (iOS until M8). The Jobs screen then has no map view. */
expect val mapsAvailable: Boolean

/** Today's jobs as pins coloured by status. [selected] is the job id of the highlighted pin. */
@Composable
expect fun JobsMap(pins: List<MapPin>, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier)

/** A map with a crosshair in the middle and a "Use this spot" button that returns the camera target. */
@Composable
expect fun PinPicker(start: LatLng?, onPick: (LatLng) -> Unit, modifier: Modifier = Modifier)

/** Looks an address up with the phone's geocoder. Null when nothing is found or there's no geocoder. */
expect suspend fun geocode(address: String): LatLng?
