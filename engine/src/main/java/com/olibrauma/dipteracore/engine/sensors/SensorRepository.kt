package com.olibrauma.dipteracore.engine.sensors

import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import androidx.core.location.LocationManagerCompat
import android.os.CancellationSignal
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.telephony.PhoneStateListener
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Subscribes to the device's sensors and publishes the latest values as a [SensorSnapshot].
 * Covers location, battery, signal strength, acceleration, temperature and light.
 */
/**
 * The sensor side read by the sending loop. **The loop looks only at these two.**
 *
 * The real one is [SensorRepository]. Unit tests pass a fake that returns fixed values.
 */
interface SensorSource {
    val snapshot: StateFlow<SensorSnapshot>

    /** Waits for the first values right after starting. What to wait for is up to the sensor side. */
    suspend fun awaitWarmUp()

    /**
     * Called before sending. Values not subscribed continuously (location with a long interval) are measured once
     * here. Waits up to [preparationMillis].
     */
    suspend fun beforeReport() = Unit

    /**
     * Upper bound of how long [beforeReport] takes (ms). 0 if there is nothing to measure. The sending loop calls
     * [beforeReport] this long before the send time (so measuring does not delay the send).
     */
    val preparationMillis: Long get() = 0L
}

class SensorRepository(private val context: Context) : SensorSource {

    private val _snapshot = MutableStateFlow(SensorSnapshot())
    override val snapshot: StateFlow<SensorSnapshot> = _snapshot.asStateFlow()

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

    private var accelerometerListener: SensorEventListener? = null
    private var lightListener: SensorEventListener? = null
    private var locationListener: LocationListener? = null
    /** Callback for API 31 and later. */
    private var signalCallback: TelephonyCallback? = null

    /** Listener for API 30 and earlier. On 31 and later, [signalCallback] is used. */
    @Suppress("DEPRECATION")
    private var phoneStateListener: PhoneStateListener? = null
    private var batteryReceiver: android.content.BroadcastReceiver? = null

    /** What is subscribed now. Null if nothing. */
    private var running: SensorNeeds? = null

    /**
     * How many times [startSignal] has been called. **Signal is counted separately.**
     *
     * The settings screen shows only signal strength, so there is no reason to wake location or acceleration for
     * it. [start] also gets the signal through this count, so opening and closing settings while sending does
     * not end the sending side's subscription.
     */
    private var signalSubscribers = 0

    /**
     * Starts subscribing according to [needs]. For location, request location permission (precise or approximate)
     * before calling. If already subscribed, the same as [update]. **Only the sending loop subscribes.** Screens do
     * not show the values, so they do not subscribe (only the signal level is subscribed separately with [startSignal]).
     *
     * Besides starting subscriptions, **values that can be read right away are read right away.** A subscription
     * only promises "tell me on the next change", so just waiting would leave some fields out of the first send
     * (acceleration arrives in a few hundred ms, but battery waits for the next broadcast, signal for the next
     * change, and location for a fix). Measured: the record right after starting had only `{"x":…,"y":…,"z":…}`.
     * Battery and temperature are values the device always has, so when they are missing it is not because they
     * cannot be read, only because they have not been delivered yet.
     */
    fun start(needs: SensorNeeds) {
        if (running != null) return update(needs)
        running = needs
        needs.feeds.forEach { startFeed(it, needs) }
    }

    /**
     * Adjusts the subscriptions to [needs] (when the fields or the interval change). Ends what is no longer needed
     * and starts what is now needed. Location is re-registered if continuous subscription changes. Does nothing if not subscribed.
     */
    fun update(needs: SensorNeeds) {
        val now = running ?: return
        running = needs
        val relocate = SensorFeed.LOCATION in now.feeds && SensorFeed.LOCATION in needs.feeds &&
            now.continuousLocation != needs.continuousLocation
        (now.feeds - needs.feeds).forEach(::stopFeed)
        if (relocate) stopFeed(SensorFeed.LOCATION)
        (needs.feeds - now.feeds).forEach { startFeed(it, needs) }
        if (relocate) startFeed(SensorFeed.LOCATION, needs)
    }

    private fun startFeed(feed: SensorFeed, needs: SensorNeeds) = when (feed) {
        SensorFeed.LOCATION -> if (needs.continuousLocation) startLocation() else Unit
        SensorFeed.ACCELERATION -> startAccelerometer()
        SensorFeed.LIGHT -> startLight()
        SensorFeed.BATTERY -> startBattery()
        SensorFeed.SIGNAL -> startSignal()
    }

    private fun stopFeed(feed: SensorFeed) {
        when (feed) {
            SensorFeed.LOCATION -> {
                locationListener?.let {
                    try {
                        locationManager?.removeUpdates(it)
                    } catch (e: SecurityException) {
                        // Ignore if the permission was revoked
                    }
                }
                locationListener = null
            }
            SensorFeed.ACCELERATION -> {
                accelerometerListener?.let { sensorManager?.unregisterListener(it) }
                accelerometerListener = null
            }
            SensorFeed.LIGHT -> {
                lightListener?.let { sensorManager?.unregisterListener(it) }
                lightListener = null
            }
            SensorFeed.BATTERY -> {
                batteryReceiver?.let { context.unregisterReceiver(it) }
                batteryReceiver = null
            }
            SensorFeed.SIGNAL -> stopSignal()
        }
    }

    /**
     * Before the first send, waits for the values that come only through callbacks.
     *
     * Everything that can be queried was queried in [start], so only acceleration remains. If acceleration is not
     * subscribed, it does not wait. It arrives in a few hundred ms. Gives up after a limit so devices without an
     * accelerometer do not wait forever.
     */
    override suspend fun awaitWarmUp() = awaitWarmUp(WARM_UP_TIMEOUT_MS)

    suspend fun awaitWarmUp(timeoutMillis: Long) {
        if (running?.feeds?.contains(SensorFeed.ACCELERATION) != true) return
        withTimeoutOrNull(timeoutMillis) { snapshot.first { it.hasAcceleration } }
    }

    /**
     * When location is not subscribed continuously (long interval), measures it once here. Waits up to
     * [CURRENT_FIX_TIMEOUT_MS]. If it cannot measure, no location is included (an old one is dropped before sending).
     */
    override suspend fun beforeReport() {
        if (preparationMillis == 0L) return
        val fix = withTimeoutOrNull(CURRENT_FIX_TIMEOUT_MS) { currentFix() } ?: return
        _snapshot.update { it.withFix(fix) }
    }

    override val preparationMillis: Long
        get() {
            val needs = running ?: return 0L
            return if (SensorFeed.LOCATION in needs.feeds && !needs.continuousLocation) CURRENT_FIX_TIMEOUT_MS else 0L
        }

    /** Measures the current location once. Null without permission or a provider. */
    private suspend fun currentFix(): Fix? {
        val manager = locationManager ?: return null
        val provider = permittedProvider(manager) ?: return null
        return suspendCancellableCoroutine { continuation ->
            val cancel = CancellationSignal()
            continuation.invokeOnCancellation { cancel.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(manager, provider, cancel, ContextCompat.getMainExecutor(context)) { location ->
                    if (continuation.isActive) continuation.resume(location?.toFix())
                }
            } catch (e: SecurityException) {
                continuation.resume(null)
            }
        }
    }

    /**
     * Subscribes to signal strength only. For the screen that shows only that.
     *
     * Counted the same way as [start]. Only the first call registers and only the last one unregisters.
     */
    fun startSignal() {
        if (signalSubscribers++ > 0) return
        startSignalStrength()
    }

    fun stopSignal() {
        if (signalSubscribers == 0) return
        if (--signalSubscribers > 0) return

        // Only set on API 31 and later. Callers also branch by API.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            signalCallback?.let { telephonyManager?.unregisterTelephonyCallback(it) }
        }
        signalCallback = null

        @Suppress("DEPRECATION")
        phoneStateListener?.let {
            telephonyManager?.listen(it, PhoneStateListener.LISTEN_NONE)
        }
        phoneStateListener = null
    }

    /**
     * Called when location permission is granted later. If subscribed, re-registers only the location
     * subscription (a subscription started without permission gets no location).
     */
    fun retryLocation() {
        val needs = running ?: return
        if (SensorFeed.LOCATION !in needs.feeds) return
        stopFeed(SensorFeed.LOCATION)
        startFeed(SensorFeed.LOCATION, needs)
    }

    /** Ends all subscriptions. */
    fun stop() {
        val needs = running ?: return
        running = null
        needs.feeds.forEach(::stopFeed)
        // **Do not keep the previous values.** Otherwise the next start would put the last location and
        // acceleration in the first send ([awaitWarmUp] would also pass at once with the leftover acceleration).
        // Signal is counted separately, so keep it if someone (the settings screen) is still watching.
        _snapshot.update { SensorSnapshot(rs = it.rs.takeIf { signalSubscribers > 0 }) }
    }

    /** The provider that matches the permission. Null without permission or if the device has none. */
    private fun permittedProvider(manager: LocationManager): String? {
        val precise = granted(Manifest.permission.ACCESS_FINE_LOCATION)
        if (!precise && !granted(Manifest.permission.ACCESS_COARSE_LOCATION)) return null
        return locationProvider(manager.allProviders, precise)
    }

    private fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun startAccelerometer() {
        val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                _snapshot.update { it.withAcceleration(event.values) }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        accelerometerListener = listener
        sensorManager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_NORMAL)
    }

    /**
     * The light sensor. **Nothing happens on devices without one** (the row stays off).
     *
     * It is used for automatic screen brightness, so almost every phone has one.
     */
    private fun startLight() {
        val light = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT) ?: return
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                _snapshot.update { it.withLight(event.values) }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        lightListener = listener
        sensorManager.registerListener(listener, light, SensorManager.SENSOR_DELAY_NORMAL)
    }

    private fun startLocation() {
        val manager = locationManager ?: return
        // requestLocationUpdates throws IllegalArgumentException for a provider the device does not have,
        // so choose from those it has. If there are none, no location is sent.
        // **Choose a provider that matches the permission.** Choosing GPS with only approximate location (COARSE)
        // throws SecurityException, and even the location network could provide never comes.
        val provider = permittedProvider(manager) ?: return
        val listener = LocationListener { location: Location ->
            _snapshot.update { it.withFix(location.toFix()) }
        }
        locationListener = listener
        try {
            manager.requestLocationUpdates(
                provider,
                MIN_LOCATION_UPDATE_INTERVAL_MS,
                MIN_LOCATION_UPDATE_DISTANCE_M,
                listener,
            )
            seedLastKnownLocation(manager)
        } catch (e: SecurityException) {
            // Without location permission, just do not send lat/lon
        }
    }

    /**
     * Until a fix comes, fills in with the most recent known location. A first GPS fix indoors can take minutes,
     * and it would keep sending without a location all that time.
     *
     * Ones that are too old are not used. Sending the last place as the current place is worse than no location.
     * A few minutes is within "still the same place", and a real fix overwrites it as soon as it comes.
     */
    private fun seedLastKnownLocation(manager: LocationManager) {
        val known = manager.getProviders(true).mapNotNull { provider ->
            try {
                manager.getLastKnownLocation(provider)?.toFix()
            } catch (e: SecurityException) {
                null
            }
        }
        val fix = freshestFix(known, now = fixClock(), maxAgeMillis = MAX_FIX_AGE_MILLIS) ?: return
        _snapshot.update { it.withFix(fix) }
    }

    /**
     * Copies an Android location into a [Fix]. **Values it does not have become null.**
     *
     * getAccuracy() returns 0.0 even for fixes without accuracy, and passing that on would claim "0 m error", the
     * strongest claim possible. Network fixes have no altitude, and bearing is missing while stationary. Passing
     * 0.0 would claim "altitude 0 m" and "facing due north", which were never measured.
     */
    private fun Location.toFix(): Fix = Fix(
        lat = latitude,
        lon = longitude,
        accuracy = accuracy.toDouble().takeIf { hasAccuracy() },
        timeMillis = time.takeIf { it > 0 },
        elapsedMillis = (elapsedRealtimeNanos / NANOS_PER_MILLI).takeIf { it > 0 },
        alt = altitude.takeIf { hasAltitude() },
        speed = speed.toDouble().takeIf { hasSpeed() },
        bearing = bearing.toDouble().takeIf { hasBearing() },
    )

    private fun startBattery() {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                intent?.let { applyBattery(it) }
            }
        }
        batteryReceiver = receiver
        // ACTION_BATTERY_CHANGED is a sticky broadcast, so registerReceiver returns the latest one immediately.
        // No need to wait for the next delivery.
        val sticky = context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        sticky?.let { applyBattery(it) }
    }

    private fun applyBattery(intent: Intent) {
        val reading = BatteryReading.of(
            level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
            scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
            tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE),
            status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1),
        )
        _snapshot.update { it.withBattery(reading) }
    }

    /**
     * Subscribes to signal strength.
     *
     * In API 31 the callback became [TelephonyCallback], and [PhoneStateListener] was deprecated. The values and
     * how they are delivered are the same, so [applySignalStrength] is the shared receiver and only registration differs.
     */
    private fun startSignalStrength() {
        val manager = telephonyManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val callback = SignalCallback()
                signalCallback = callback
                manager.registerTelephonyCallback(ContextCompat.getMainExecutor(context), callback)
            } else {
                @Suppress("DEPRECATION")
                val listener = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                        applySignalStrength(signalStrength)
                    }
                }
                phoneStateListener = listener
                @Suppress("DEPRECATION")
                manager.listen(listener, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS)
            }
            // Do not wait for the next change. The current value can be queried (API 29 and later).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                manager.signalStrength?.let { applySignalStrength(it) }
            }
        } catch (e: SecurityException) {
            // On devices or OS versions without READ_PHONE_STATE, just do not send rs
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private inner class SignalCallback :
        TelephonyCallback(),
        TelephonyCallback.SignalStrengthsListener {
        override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
            applySignalStrength(signalStrength)
        }
    }

    private fun applySignalStrength(signalStrength: SignalStrength) {
        val level = try {
            signalStrength.level
        } catch (e: Exception) {
            null
        }
        _snapshot.update { it.withSignal(level) }
    }

    /** The current time (to compare how old the location is). */
    private fun fixClock() = FixClock(System.currentTimeMillis(), SystemClock.elapsedRealtime())

    companion object {
        private const val NANOS_PER_MILLI = 1_000_000L
        private const val MIN_LOCATION_UPDATE_INTERVAL_MS = 5_000L
        private const val MIN_LOCATION_UPDATE_DISTANCE_M = 0f

        /** Upper bound of the wait when measuring once just before sending ([beforeReport]). */
        private const val CURRENT_FIX_TIMEOUT_MS = 30_000L

        /** Upper bound for [awaitWarmUp]. Well below the send interval. */
        private const val WARM_UP_TIMEOUT_MS = 3_000L
    }
}

/**
 * Chooses the provider for location. **GPS if available; otherwise fused (combining GPS, Wi-Fi, cell towers and
 * sensors); otherwise network (Wi-Fi and cell towers).** Null if none. Passive does not measure by itself, so it
 * is never chosen.
 *
 * **Some devices have no GPS** (Wi-Fi-only tablets and so on). Looking only for GPS would mean such devices never
 * send a location, even when Wi-Fi knows it. Network locations are less accurate and lack altitude and bearing,
 * but [Fix] expresses that with null.
 *
 * **With only approximate location permission (COARSE), GPS is not chosen.** GPS needs precise location permission
 * (FINE); without it, subscribing itself throws SecurityException.
 *
 * @param available Providers on the device (LocationManager.getAllProviders).
 * @param precise Whether precise location permission is granted.
 */
internal fun locationProvider(available: Collection<String>, precise: Boolean): String? =
    LocationProviders.filter { precise || it != LocationManager.GPS_PROVIDER }.firstOrNull { it in available }

/**
 * Order of preference. "fused" is the same value as LocationManager.FUSED_PROVIDER (API 31) and may exist on
 * devices with API 30 or earlier too. [locationProvider] checks whether the device has it.
 */
private val LocationProviders = listOf(LocationManager.GPS_PROVIDER, "fused", LocationManager.NETWORK_PROVIDER)
