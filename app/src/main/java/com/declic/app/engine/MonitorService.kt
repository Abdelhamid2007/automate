package com.declic.app.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.declic.app.data.Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Service de premier plan qui surveille l'état du téléphone. */
class MonitorService : Service() {

    companion object {
        private const val NOTIF_ID = 1

        /** Démarre ou arrête le service selon le réglage de l'utilisateur. */
        fun sync(ctx: Context) {
            val intent = Intent(ctx, MonitorService::class.java)
            if (Repository.data.value.serviceEnabled) {
                runCatching { ContextCompat.startForegroundService(ctx, intent) }
                    .onFailure { RunLog.add("⚠ Impossible de démarrer la surveillance : ${it.message}") }
            } else {
                ctx.stopService(intent)
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tickJob: Job? = null
    private var locationActive = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var lastForegroundCheck = 0L

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onBattery(intent)
    }

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }
            val name = deviceName(device) ?: return
            when (intent.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED ->
                    Engine.updateState(this@MonitorService) { it.copy(btDevices = it.btDevices + name) }
                BluetoothDevice.ACTION_ACL_DISCONNECTED ->
                    Engine.updateState(this@MonitorService) { it.copy(btDevices = it.btDevices - name) }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {}
            }
        }
    }

    private val bluetoothOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val st = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)
            if (st == BluetoothAdapter.STATE_OFF) Engine.updateState(this@MonitorService) { it.copy(btDevices = emptySet()) }
        }
    }

    private val locationListener = LocationListener { loc: Location ->
        Engine.updateState(this) { it.copy(lat = loc.latitude, lon = loc.longitude) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ServiceCompat.startForeground(
            this, NOTIF_ID, Notifier.serviceNotification(this, "Démarrage…"),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        RunLog.add("Surveillance démarrée")

        ContextCompat.registerReceiver(
            this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_EXPORTED,
        )?.let { onBattery(it) }

        ContextCompat.registerReceiver(
            this, bluetoothReceiver,
            IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            },
            ContextCompat.RECEIVER_EXPORTED,
        )
        ContextCompat.registerReceiver(
            this, bluetoothOffReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED,
        )
        loadConnectedBluetooth()
        registerWifi()

        // Réagit aux modifications des profils et met à jour la notification permanente.
        scope.launch {
            Repository.data.combine(Engine.activeProfiles) { d, a -> d to a }.collect { (d, a) ->
                if (!d.serviceEnabled) {
                    stopSelf()
                    return@collect
                }
                configureLocation(Engine.usesLocation(d.profiles))
                Engine.evaluate(this@MonitorService)
                val names = d.profiles.filter { it.id in a }.map { it.name }
                val text = if (names.isEmpty()) "Aucun profil actif" else "Actifs : " + names.joinToString(", ")
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIF_ID, Notifier.serviceNotification(this@MonitorService, text))
            }
        }
        startTicker()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        scope.cancel()
        runCatching { unregisterReceiver(batteryReceiver) }
        runCatching { unregisterReceiver(bluetoothReceiver) }
        runCatching { unregisterReceiver(bluetoothOffReceiver) }
        networkCallback?.let { cb ->
            runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(cb) }
        }
        configureLocation(false)
        Engine.activeProfiles.value = emptySet()
        RunLog.add("Surveillance arrêtée")
        super.onDestroy()
    }

    // ---------- Batterie ----------

    private fun onBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
        Engine.updateState(this) { it.copy(battery = pct, charging = plugged) }
    }

    // ---------- Heure + application au premier plan ----------

    private fun startTicker() {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (isActive) {
                val needApps = Engine.usesApps(Repository.data.value.profiles)
                if (needApps) checkForegroundApp()
                Engine.evaluate(this@MonitorService)
                delay(if (needApps) 2_000 else 15_000)
            }
        }
    }

    private fun checkForegroundApp() {
        val usm = getSystemService(UsageStatsManager::class.java) ?: return
        val end = System.currentTimeMillis()
        val start = if (lastForegroundCheck == 0L) end - 60_000 else lastForegroundCheck - 1_000
        lastForegroundCheck = end
        val events = runCatching { usm.queryEvents(start, end) }.getOrNull() ?: return
        val ev = UsageEvents.Event()
        var last: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(ev)
            if (ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED) last = ev.packageName
        }
        if (last != null) Engine.updateState(this) { it.copy(foregroundApp = last) }
    }

    // ---------- Wi-Fi ----------

    private fun registerWifi() {
        val cm = getSystemService(ConnectivityManager::class.java)
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        val cb = if (Build.VERSION.SDK_INT >= 31) {
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = onWifi(caps)
                override fun onLost(network: Network) = onWifiLost()
            }
        } else {
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = onWifi(caps)
                override fun onLost(network: Network) = onWifiLost()
            }
        }
        runCatching { cm.registerNetworkCallback(request, cb) }
            .onSuccess { networkCallback = cb }
            .onFailure { RunLog.add("⚠ Wi-Fi : ${it.message}") }
    }

    private fun onWifi(caps: NetworkCapabilities) {
        val info: WifiInfo? = if (Build.VERSION.SDK_INT >= 31) {
            caps.transportInfo as? WifiInfo
        } else {
            @Suppress("DEPRECATION")
            getSystemService(WifiManager::class.java).connectionInfo
        }
        val ssid = cleanSsid(info?.ssid)
        Engine.updateState(this) { it.copy(wifiConnected = true, wifiSsid = ssid) }
    }

    private fun onWifiLost() {
        Engine.updateState(this) { it.copy(wifiConnected = false, wifiSsid = "") }
    }

    private fun cleanSsid(raw: String?): String {
        if (raw == null || raw == WifiManager.UNKNOWN_SSID) return ""
        return raw.removeSurrounding("\"")
    }

    // ---------- Bluetooth ----------

    private fun hasBtPermission() = Build.VERSION.SDK_INT < 31 ||
        checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun deviceName(device: BluetoothDevice?): String? {
        if (device == null || !hasBtPermission()) return null
        return runCatching { device.name ?: device.address }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun loadConnectedBluetooth() {
        if (!hasBtPermission()) return
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter ?: return
        if (!adapter.isEnabled) return
        for (profile in listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET)) {
            runCatching {
                adapter.getProfileProxy(this, object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                        val names = runCatching { proxy.connectedDevices.mapNotNull { deviceName(it) } }.getOrDefault(emptyList())
                        if (names.isNotEmpty()) Engine.updateState(this@MonitorService) { it.copy(btDevices = it.btDevices + names) }
                        runCatching { adapter.closeProfileProxy(p, proxy) }
                    }
                    override fun onServiceDisconnected(p: Int) {}
                }, profile)
            }
        }
    }

    // ---------- Localisation ----------

    @SuppressLint("MissingPermission")
    private fun configureLocation(enable: Boolean) {
        val lm = getSystemService(LocationManager::class.java) ?: return
        val allowed = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (enable && allowed && !locationActive) {
            val provider = when {
                Build.VERSION.SDK_INT >= 31 && lm.hasProvider(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                else -> LocationManager.GPS_PROVIDER
            }
            runCatching {
                lm.requestLocationUpdates(provider, 60_000L, 30f, locationListener, Looper.getMainLooper())
                lm.getLastKnownLocation(provider)?.let { loc ->
                    Engine.updateState(this) { it.copy(lat = loc.latitude, lon = loc.longitude) }
                }
                locationActive = true
            }.onFailure { RunLog.add("⚠ Localisation : ${it.message}") }
        } else if (!enable && locationActive) {
            runCatching { lm.removeUpdates(locationListener) }
            locationActive = false
        }
    }
}
