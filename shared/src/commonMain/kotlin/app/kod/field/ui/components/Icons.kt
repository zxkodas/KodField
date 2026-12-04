package app.kod.field.ui.components

import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.kod.field.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.vectorResource

/**
 * The app's icons: Material Symbols (outlined, weight 400, 24dp), stored as vector drawables in
 * composeResources/drawable. "Filled" variants are for the selected navigation item.
 */
object KodIcons {
    val Back = Res.drawable.ic_arrow_back
    val Call = Res.drawable.ic_call
    val Directions = Res.drawable.ic_directions
    val Add = Res.drawable.ic_add
    val Check = Res.drawable.ic_check
    val Camera = Res.drawable.ic_photo_camera
    val Gallery = Res.drawable.ic_image
    val Jobs = Res.drawable.ic_work
    val JobsFilled = Res.drawable.ic_work_filled
    val Clients = Res.drawable.ic_contacts
    val ClientsFilled = Res.drawable.ic_contacts_filled
    val Team = Res.drawable.ic_group
    val TeamFilled = Res.drawable.ic_group_filled
    val Offline = Res.drawable.ic_cloud_off
    val Sync = Res.drawable.ic_sync
    val Map = Res.drawable.ic_map
    val List = Res.drawable.ic_view_list
    val Dropdown = Res.drawable.ic_expand_more
    val Close = Res.drawable.ic_close
    val Delete = Res.drawable.ic_delete
    val Edit = Res.drawable.ic_edit
    val Share = Res.drawable.ic_share
    val Pdf = Res.drawable.ic_picture_as_pdf
    val Signature = Res.drawable.ic_signature
    val Time = Res.drawable.ic_schedule
    val Place = Res.drawable.ic_location_on
    val More = Res.drawable.ic_more_vert
    val SignOut = Res.drawable.ic_logout
    val SwitchView = Res.drawable.ic_swap_horiz
    val Copy = Res.drawable.ic_content_copy
    val Error = Res.drawable.ic_error
    val Info = Res.drawable.ic_info
    val Person = Res.drawable.ic_person
    val Business = Res.drawable.ic_storefront
    val Quote = Res.drawable.ic_request_quote
    val Checklist = Res.drawable.ic_checklist
    val NotificationsOff = Res.drawable.ic_notifications_off
    val Settings = Res.drawable.ic_settings
    val Brand = Res.drawable.ic_brand
}

/**
 * An icon. Pass [contentDescription] when the icon is the only thing saying what a control does;
 * leave it null when a text label next to it already does.
 */
@Composable
fun KodIcon(
    icon: DrawableResource,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    Icon(vectorResource(icon), contentDescription = contentDescription, modifier = modifier, tint = tint)
}
