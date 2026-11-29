package com.aakash.nrtoggle

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.TileService
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import rikka.shizuku.Shizuku

private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

/** Opens the Shizuku app, or null when it isn't installed. */
fun shizukuIntent(context: Context): Intent? =
    context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)

/** Setup checklist plus the same switch as the tile. */
class MainActivity : ComponentActivity() {

    private var state by mutableStateOf<NrState?>(null)
    private var busy by mutableStateOf(false)
    private var switchError by mutableStateOf<String?>(null)

    private val onBinder = Shizuku.OnBinderReceivedListener { refresh() }
    private val onBinderDead = Shizuku.OnBinderDeadListener { refresh() }
    private val onShizukuPermission = Shizuku.OnRequestPermissionResultListener { _, _ -> refresh() }

    private val phonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Denied for good: the dialog no longer shows, so send them to the app's settings page.
        if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.READ_PHONE_STATE)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
        refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val main = Handler(Looper.getMainLooper())
        Shizuku.addBinderReceivedListenerSticky(onBinder, main)
        Shizuku.addBinderDeadListener(onBinderDead, main)
        Shizuku.addRequestPermissionResultListener(onShizukuPermission, main)
        setContent {
            NrTheme {
                Screen(
                    state = state,
                    busy = busy,
                    error = switchError ?: state?.error,
                    onToggle = ::toggle,
                    onOpenShizuku = ::openShizuku,
                    onAllowShizuku = ::allowShizuku,
                    onAllowPhone = { phonePermission.launch(Manifest.permission.READ_PHONE_STATE) },
                    onAddTile = if (Build.VERSION.SDK_INT >= 33) ::addTile else null,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(onBinder)
        Shizuku.removeBinderDeadListener(onBinderDead)
        Shizuku.removeRequestPermissionResultListener(onShizukuPermission)
        super.onDestroy()
    }

    private fun refresh() {
        NrMode.async({ NrMode.read(this) }) { state = it }
    }

    private fun toggle(nrOnly: Boolean) {
        val sim = state?.sim ?: return
        busy = true
        NrMode.async({ NrMode.set(sim, nrOnly) to NrMode.read(this) }) { (error, fresh) ->
            switchError = error
            state = fresh
            busy = false
            TileService.requestListeningState(this, ComponentName(this, NrTileService::class.java))
        }
    }

    private fun openShizuku() {
        startActivity(
            shizukuIntent(this)
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$SHIZUKU_PACKAGE")),
        )
    }

    private fun allowShizuku() {
        val deniedForGood = runCatching { Shizuku.shouldShowRequestPermissionRationale() }.getOrDefault(false)
        // After "Deny and don't ask again" the prompt no longer shows; it's re-enabled in Shizuku's app list.
        if (deniedForGood) openShizuku() else runCatching { Shizuku.requestPermission(0) }
    }

    @RequiresApi(33)
    private fun addTile() {
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, NrTileService::class.java),
            getString(R.string.tile_label),
            Icon.createWithResource(this, R.drawable.ic_tile_5g),
            mainExecutor,
        ) { }
    }
}

@Composable
private fun NrTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
private fun Screen(
    state: NrState?,
    busy: Boolean,
    error: String?,
    onToggle: (Boolean) -> Unit,
    onOpenShizuku: () -> Unit,
    onAllowShizuku: () -> Unit,
    onAllowPhone: () -> Unit,
    onAddTile: (() -> Unit)?,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .safeDrawingPadding()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Jio NR only", style = MaterialTheme.typography.headlineMedium)

            ToggleCard(state, busy, onToggle)
            if (error != null) {
                Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            Text("Setup", style = MaterialTheme.typography.titleMedium)
            Step(
                title = "Shizuku is running",
                detail = "Open Shizuku and start it. You only need to do this again after the phone restarts.",
                done = state?.shizukuRunning == true,
                action = "Open Shizuku",
                onAction = onOpenShizuku,
            )
            Step(
                title = "Shizuku access",
                detail = "Lets this app change the network mode.",
                done = state?.shizukuAllowed == true,
                action = "Allow",
                enabled = state?.shizukuRunning == true,
                onAction = onAllowShizuku,
            )
            Step(
                title = "Phone access",
                detail = "Only used to find your Jio SIM.",
                done = state?.phoneAllowed == true,
                action = "Allow",
                onAction = onAllowPhone,
            )
            val sim = state?.sim
            Step(
                title = "Jio SIM",
                detail = when {
                    sim != null -> "${sim.name} in SIM ${sim.slot + 1}"
                    state?.phoneAllowed == true -> "No Jio SIM found"
                    else -> "Needs phone access"
                },
                done = sim != null,
            )
            if (onAddTile != null) {
                OutlinedButton(onClick = onAddTile, modifier = Modifier.fillMaxWidth()) {
                    Text("Add tile to Quick Settings")
                }
            } else {
                Text(
                    "To add the tile, open Quick Settings, tap the pencil icon and drag \"NR only\" into place.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Text("Good to know", style = MaterialTheme.typography.titleMedium)
            Note("Shizuku keeps running when you close or swipe away apps, with mobile data on or off. It stops when the phone restarts. Some phones also stop it if you turn off USB debugging, so leave that on.")
            Note("The mode you pick stays set after Shizuku stops. Shizuku is only needed to switch.")
            Note("With NR only on, you have no signal where Jio 5G isn't available, and calls work only where Jio offers voice over 5G (VoNR). If calls fail, turn it off.")
        }
    }
}

@Composable
private fun ToggleCard(state: NrState?, busy: Boolean, onToggle: (Boolean) -> Unit) {
    val on = state?.nrOnly == true
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("NR only (5G SA)", style = MaterialTheme.typography.titleLarge)
                Text(
                    when {
                        state == null -> "Checking…"
                        !state.ready -> "Finish the setup below"
                        on -> "On: Jio uses 5G standalone only"
                        else -> "Off: 5G/4G/3G/2G auto"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = on, onCheckedChange = onToggle, enabled = state?.ready == true && !busy)
        }
    }
}

@Composable
private fun Step(
    title: String,
    detail: String,
    done: Boolean,
    action: String? = null,
    enabled: Boolean = true,
    onAction: () -> Unit = {},
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (done) "✓" else "•",
            style = MaterialTheme.typography.titleLarge,
            color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(32.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (action != null && !done) {
            FilledTonalButton(onClick = onAction, enabled = enabled, modifier = Modifier.padding(start = 12.dp)) {
                Text(action)
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
