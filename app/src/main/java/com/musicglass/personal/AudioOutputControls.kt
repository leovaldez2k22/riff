package com.musicglass.personal

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import com.musicglass.sync.RemoteCommand
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * The audio device type of the selected system route, or -1 when it cannot be told. MediaRoute2Info.getType
 * arrived in API 34: an older phone has no such method, and asking for it ends the app (found on API 31, Q14).
 */
@android.annotation.SuppressLint("InlinedApi") // the constants are plain numbers; only the call needs API 34
internal fun routeDeviceType(sdk: Int, hasRoute: Boolean, routeType: () -> Int): Int = when {
    !hasRoute -> AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
    sdk < 34 -> -1
    else -> when(routeType()) {
        android.media.MediaRoute2Info.TYPE_BUILTIN_SPEAKER->AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        android.media.MediaRoute2Info.TYPE_WIRED_HEADSET->AudioDeviceInfo.TYPE_WIRED_HEADSET
        android.media.MediaRoute2Info.TYPE_WIRED_HEADPHONES->AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        android.media.MediaRoute2Info.TYPE_BLUETOOTH_A2DP->AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        android.media.MediaRoute2Info.TYPE_BLE_HEADSET->AudioDeviceInfo.TYPE_BLE_HEADSET
        else->-1
    }
}

/**
 * The same for a phone that cannot be asked (Android 11 and 12): the Bluetooth device the route is named after, or else a
 * cable, or else the phone itself. [outputs] are the connected devices' types and names.
 */
internal fun connectedOutputType(outputs: List<Pair<Int, String>>, routeName: String): Int =
    outputs.firstOrNull { (type, name) -> type in setOf(8, 23, 26, 27) && name.isNotBlank() && name.equals(routeName, ignoreCase = true) }?.first
        ?: outputs.firstOrNull { it.first in setOf(3, 4, 11, 22) }?.first
        ?: if (outputs.any { it.first in setOf(8, 23, 26, 27) }) -1 else AudioDeviceInfo.TYPE_BUILTIN_SPEAKER

/** Uses the system music stream and the platform's own phone/Bluetooth output picker. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun AudioOutputControls(onLyrics: (() -> Unit)?, onQueue: (() -> Unit)?,
    onNotice: (String) -> Unit = {}, localPlaying: () -> Boolean = { false }) {
    val link = wifiSyncLink
    val laptop = link?.connected
    val remote = laptop?.takeIf { link.controllingLaptop && link.handler.laptopPlaying != null }
    val remoteVolume = link?.handler?.laptopPlaying?.volume ?: -1f
    var pendingVolume by remember(remote) { mutableStateOf<Float?>(null) }
    var lastRemoteVolume by remember(remote) { mutableStateOf<Float?>(null) }
    var remoteDragging by remember(remote) { mutableStateOf(false) }
    val queueLabel = string(if (remote == null) R.string.open_queue else R.string.wifi_sync_queue_control_off)
    LaunchedEffect(pendingVolume, remoteDragging, remote) {
        val next = pendingVolume ?: return@LaunchedEffect
        if (remote == null) return@LaunchedEffect
        if (remoteDragging) delay(120)
        if (next != lastRemoteVolume) {
            link.remote(RemoteCommand.SetVolume(next))
            lastRemoteVolume = next
        }
        if (!remoteDragging) {
            delay(600)
            pendingVolume = null
            lastRemoteVolume = null
        }
    }
    val context = LocalContext.current
    val largeText = LocalDensity.current.fontScale >= 1.6f
    val audio = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val router = remember(context) { MediaRouter2.getInstance(context) }
    var maxVolume by remember(audio) { mutableIntStateOf(15) }
    var volume by remember(audio) { mutableIntStateOf(8) }
    var routeName by remember { mutableStateOf(string(R.string.this_phone)) }
    var routeKind by remember { mutableStateOf(OutputKind.Phone) }
    // Feature 19: speakers on the Wi-Fi, where Google Play services are on the phone.
    var canCast by remember(context) { mutableStateOf(false) }
    var castName by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var outputBounds by remember { mutableStateOf<androidx.compose.ui.unit.IntRect?>(null) }
    val phoneOutputs: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 34) router.showSystemOutputSwitcher()
        else runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
    }
    val mediaAttributes = remember { AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build() }
    // The slider sets the volume itself while it is dragged; the observer then leaves it alone, so the thumb does not jump.
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(audio, context) {
        val (maxV, curV) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) to
                audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        }
        maxVolume = maxV
        if (!dragging) volume = curV
        canCast = castAvailable(context)
    }
    // Read once, then again only when the system says something changed (3.4.4): no binder calls on a timer while the
    // player is open. Every listener is removed when the controls leave the screen.
    DisposableEffect(audio, router, canCast) {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val main = androidx.core.content.ContextCompat.getMainExecutor(context)
        fun readVolume() { if (!dragging) volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC) }
        fun readRoute() {
            val routed = if(Build.VERSION.SDK_INT>=33) runCatching {audio.getAudioDevicesForAttributes(mediaAttributes)}.getOrDefault(emptyList()) else emptyList()
            val route=router.systemController.selectedRoutes.firstOrNull()
            val device=routed.firstOrNull()
            val type=device?.type ?: if(Build.VERSION.SDK_INT<34 && route!=null) connectedOutputType(
                audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map {it.type to it.productName?.toString().orEmpty()},route.name.toString())
                else routeDeviceType(Build.VERSION.SDK_INT,route!=null) {if(Build.VERSION.SDK_INT>=34) route!!.type else -1}
            routeName=if(type in setOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)) string(R.string.this_phone)
                else device?.productName?.toString()?.takeIf(String::isNotBlank) ?:route?.name?.toString()?:string(R.string.audio_output)
            routeKind=outputKind(type,routeName)
            castName=if(canCast) castingTo(context) else null
            castName?.let {routeName=it;routeKind=OutputKind.Cast}
        }
        val devices = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = readRoute()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = readRoute()
        }
        val stopVolume = SystemVolumeObserver.watch(context) { level -> if (!dragging) volume = level }
        val routes = object : MediaRouter2.RouteCallback() { override fun onRoutesUpdated(routes: List<android.media.MediaRoute2Info>) = readRoute() }
        val controls = object : MediaRouter2.ControllerCallback() { override fun onControllerUpdated(controller: MediaRouter2.RoutingController) = readRoute() }
        val transfers = object : MediaRouter2.TransferCallback() {
            override fun onTransfer(oldController: MediaRouter2.RoutingController, newController: MediaRouter2.RoutingController) = readRoute()
        }
        audio.registerAudioDeviceCallback(devices, handler)
        // An empty, passive preference: told of changes the system already knows, without starting a scan.
        router.registerRouteCallback(main, routes, android.media.RouteDiscoveryPreference.Builder(emptyList(), false).build())
        router.registerControllerCallback(main, controls); router.registerTransferCallback(main, transfers)
        var disposed = false
        val stopCast = if (canCast) watchCastSessions(context) { if (!disposed) readRoute() } else null
        handler.post { if (!disposed) { readVolume(); readRoute() } }
        onDispose {
            disposed = true
            audio.unregisterAudioDeviceCallback(devices); stopVolume()
            router.unregisterRouteCallback(routes); router.unregisterControllerCallback(controls); router.unregisterTransferCallback(transfers)
            stopCast?.invoke()
        }
    }
    val outputName = remote?.name ?: routeName
    val outputKindLabel = if (remote != null) string(R.string.wifi_sync_linked) else routeKind.label
    val zeroVolume = if (remote != null) (pendingVolume ?: remoteVolume) == 0f else volume == 0
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (zeroVolume) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeDown,
                contentDescription = null, tint = White.copy(alpha = .5f), modifier = Modifier.size(RiffPlayer.volumeIcon))
            if (remote != null) ThinSlider(value = (pendingVolume ?: remoteVolume).coerceIn(0f, 1f),
                onValueChange = { remoteDragging = true; pendingVolume = it }, onValueChangeFinished = { remoteDragging = false },
                valueRange = 0f..1f, enabled = remoteVolume >= 0f, haptics = SliderHaptics.Volume,
                idle = RiffPlayer.volumeIdle, dragged = RiffPlayer.volumeDragged,
                modifier = Modifier.weight(1f).padding(horizontal = RiffPlayer.volumeInset).testTag("player_volume").semantics {
                    contentDescription = string(R.string.volume)
                })
            else ThinSlider(value = volume.toFloat().coerceIn(0f,maxVolume.toFloat()), idle = RiffPlayer.volumeIdle, dragged = RiffPlayer.volumeDragged,
                onValueChange={ next -> dragging=true;volume=next.roundToInt().coerceIn(0,maxVolume)
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC,volume,0) },onValueChangeFinished={dragging=false},valueRange=0f..maxVolume.toFloat(),haptics=SliderHaptics.Volume,
                modifier=Modifier.weight(1f).padding(horizontal=8.dp).testTag("player_volume").semantics {
                    contentDescription=string(R.string.volume)
                    stateDescription=if(volume==0) string(R.string.muted) else "${volume*100/maxVolume.coerceAtLeast(1)} percent"
                })
            Icon(Icons.Rounded.VolumeUp, contentDescription = null, tint = White.copy(alpha = .5f),
                modifier = Modifier.size(RiffPlayer.volumeIcon))
        }
        PlayerBottomRow(
            output = if (remote != null) OutputKind.Laptop else if (castName != null) OutputKind.Cast else routeKind,
            outputName = outputName.takeUnless { largeText }, remote = remote != null,
            outputLabel = string(R.string.change_audio_output_x_x, outputKindLabel, outputName), queueLabel = queueLabel,
            onLyrics = onLyrics, onOutput = { uiHaptic(); if (canCast || laptop != null) picking = true else phoneOutputs() },
            onOutputBounds = { outputBounds = it }, onQueue = onQueue)
    }
    CastPicker(picking, outputBounds, castName, onPhoneOutputs = phoneOutputs, onDismiss = { picking = false },
        canCast = canCast, link = link, localPlaying = localPlaying, onNotice = onNotice,
        onProjectLyrics = {
            if (link != null && laptop != null && link.projectLyricsToLaptop()) {
                onNotice(string(R.string.wifi_sync_projecting_lyrics, laptop.name))
            }
        })
}

/** Compact output pill + volume slider for the full-screen video player's top bar, reusing the system audio/Cast controls. */
@Composable internal fun FullScreenAudioControls(onNotice: (String) -> Unit, localPlaying: () -> Boolean, onInteraction: () -> Unit = {},
    onPickerOpenChange: (Boolean) -> Unit = {}, brief: Boolean = false, ground: Modifier = Modifier.clip(CircleShape).background(RiffFullPlayer.pill), sign: ImageVector? = null) {
    val context = LocalContext.current
    val audio = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val router = remember(context) { MediaRouter2.getInstance(context) }
    var maxVolume by remember(audio) { mutableIntStateOf(15) }
    var volume by remember(audio) { mutableIntStateOf(8) }
    var dragging by remember { mutableStateOf(false) }
    var routeName by remember { mutableStateOf(string(R.string.this_phone)) }
    var routeKind by remember { mutableStateOf(OutputKind.Phone) }
    var canCast by remember(context) { mutableStateOf(false) }
    var castName by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var outputBounds by remember { mutableStateOf<androidx.compose.ui.unit.IntRect?>(null) }
    LaunchedEffect(picking) { onPickerOpenChange(picking) }
    DisposableEffect(Unit) { onDispose { onPickerOpenChange(false) } }
    val link = wifiSyncLink; val laptop = link?.connected
    val phoneOutputs: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 34) router.showSystemOutputSwitcher()
        else runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
    }
    LaunchedEffect(audio, context) {
        val (maxV, curV) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) to audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        }
        maxVolume = maxV; if (!dragging) volume = curV; canCast = castAvailable(context)
        val route = router.systemController.selectedRoutes.firstOrNull()
        val type = routeDeviceType(Build.VERSION.SDK_INT, route != null) { if (Build.VERSION.SDK_INT >= 34) route!!.type else -1 }
        routeName = if (type in setOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)) string(R.string.this_phone)
            else route?.name?.toString()?.takeIf(String::isNotBlank) ?: string(R.string.this_phone)
        routeKind = outputKind(type, routeName)
        castName = if (canCast) castingTo(context) else null
        castName?.let { routeName = it; routeKind = OutputKind.Cast }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        val outputLabel = string(R.string.change_audio_output_x_x, routeKind.label, routeName)
        Row(Modifier.sizeIn(minWidth = RiffSpace.touch, minHeight = RiffSpace.touch).then(ground)
            .clickable(role = Role.Button) { uiHaptic(); onInteraction(); if (canCast || laptop != null) picking = true else phoneOutputs() }
            .onGloballyPositioned { outputBounds = it.boundsInWindow().roundToIntRect() }
            .padding(horizontal = RiffSpace.rowGap).semantics { contentDescription = outputLabel }.testTag("fs_output"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap, Alignment.CenterHorizontally)) {
            Icon(sign ?: routeKind.icon, null, tint = White, modifier = Modifier.size(if (sign == null) RiffPlayer.volumeIcon else RiffSpace.icon))
            if (!brief) Text(routeName, color = White, style = RiffFullPlayer.subtitle.here(), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = RiffFullPlayer.volumeWidth))
        }
        if (!brief) Row(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).background(RiffFullPlayer.pill).padding(horizontal = RiffSpace.rowGap),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap)) {
            Icon(if (volume == 0) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, null, tint = White, modifier = Modifier.size(RiffPlayer.volumeIcon))
            ThinSlider(value = volume.toFloat().coerceIn(0f, maxVolume.toFloat()), idle = RiffPlayer.volumeIdle, dragged = RiffPlayer.volumeDragged,
                onValueChange = { next -> dragging = true; onInteraction(); volume = next.roundToInt().coerceIn(0, maxVolume); audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0) },
                onValueChangeFinished = { dragging = false }, valueRange = 0f..maxVolume.toFloat(), haptics = SliderHaptics.Volume,
                modifier = Modifier.width(RiffFullPlayer.volumeWidth).testTag("fs_volume").semantics {
                    contentDescription = string(R.string.volume)
                    stateDescription = if (volume == 0) string(R.string.muted) else "${volume * 100 / maxVolume.coerceAtLeast(1)} percent"
                })
        }
    }
    CastPicker(picking, outputBounds, castName, onPhoneOutputs = phoneOutputs, onDismiss = { picking = false; onInteraction() },
        canCast = canCast, link = link, localPlaying = localPlaying, onNotice = onNotice)
}
