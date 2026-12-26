package io.github.kiobyte.glasswall.hook

import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import io.github.kiobyte.glasswall.config.LocationConfig
import io.github.kiobyte.glasswall.config.LocationSpoofMode
import io.github.kiobyte.glasswall.config.SpoofSanitizers
import java.util.WeakHashMap
import java.util.concurrent.Executor
import java.util.function.Consumer
import kotlin.random.Random

/**
 * Module 3: Three-layer R8-resilient location spoofing.
 *
 * Layer 1: [LocationManager] framework APIs (last known, current, updates, GNSS callbacks).
 * Layer 2: [Location] framework getters & mock flags — catches EVERY Location delivered via
 *          Google Play Services (`FusedLocationProviderClient` / `LocationResult`) even when
 *          GMS client classes are heavily R8-obfuscated in commercial APKs like Claude.
 * Layer 3: Soft-hook un-obfuscated GMS `LocationResult` when present (for EMPTY mode).
 */
class LocationSpoofHooker(
    private val config: LocationConfig,
    private val verbose: Boolean
) : YukiBaseHooker() {

    /**
     * Caches a consistent jittered coordinate per [Location] object identity so repeated
     * `getLatitude()`/`getLongitude()` calls on the same object never jump erratically.
     */
    private val perLocationCoords = WeakHashMap<Location, Pair<Double, Double>>()

    override fun onHook() {
        hookLocationManager()
        hookLocationObject()
        hookGmsLocationResultIfPresent()

        if (verbose) {
            YLog.debug(
                "LocationSpoofHooker installed (mode=${config.mode}, lat=${config.latitude}, lon=${config.longitude})"
            )
        }
    }

    private fun coordsFor(location: Location): Pair<Double, Double> {
        synchronized(perLocationCoords) {
            return perLocationCoords.getOrPut(location) {
                SpoofSanitizers.applyCoordinateJitter(
                    latitude = config.latitude,
                    longitude = config.longitude,
                    jitterEnabled = config.jitterEnabled,
                    unitRandomLat = Random.nextDouble(-1.0, 1.0),
                    unitRandomLon = Random.nextDouble(-1.0, 1.0)
                )
            }
        }
    }

    private fun createSpoofLocation(provider: String?): Location {
        val safeProvider = provider?.takeIf { it.isNotBlank() } ?: LocationManager.FUSED_PROVIDER
        val (lat, lon) = SpoofSanitizers.applyCoordinateJitter(
            latitude = config.latitude,
            longitude = config.longitude,
            jitterEnabled = config.jitterEnabled
        )
        return Location(safeProvider).apply {
            latitude = lat
            longitude = lon
            altitude = config.altitude
            accuracy = config.accuracyMeters
            speed = 0f
            bearing = 0f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            isMock = false
            synchronized(perLocationCoords) {
                perLocationCoords[this] = lat to lon
            }
        }
    }

    private fun hookLocationManager() {
        LocationManager::class.resolve().optional().apply {
            // Use `after` so if the host lacks Location permission, Android naturally throws
            // SecurityException just like a stock phone (returning a Location without permission
            // would leak the presence of an Xposed hook).
            firstMethodOrNull {
                name = "getLastKnownLocation"
                parameters(String::class)
            }?.hook {
                after {
                    if (throwable != null) return@after
                    result = if (config.mode == LocationSpoofMode.EMPTY) {
                        null
                    } else {
                        createSpoofLocation(firstArg().getOrNull<String>())
                    }
                }
            }

            // Covers both Android 11+ getCurrentLocation overloads
            method {
                name = "getCurrentLocation"
            }.hookAll {
                intercept {
                    val provider = firstArg().getOrNull<String>()
                    val executor = args.firstOrNull { it is Executor } as? Executor
                    @Suppress("UNCHECKED_CAST")
                    val consumer = args.firstOrNull { it is Consumer<*> } as? Consumer<Location?>
                    val fakeLoc = if (config.mode == LocationSpoofMode.EMPTY) {
                        null
                    } else {
                        createSpoofLocation(provider)
                    }
                    if (consumer != null) {
                        val deliver = Runnable {
                            try {
                                consumer.accept(fakeLoc)
                            } catch (_: Throwable) {
                                // Ignore host callback exceptions
                            }
                        }
                        if (executor != null) {
                            executor.execute(deliver)
                        } else {
                            Handler(Looper.getMainLooper()).post(deliver)
                        }
                    }
                    null
                }
            }

            // Intercept continuous/single updates without leaking real GPS or leaving listeners stuck
            method {
                name = "requestLocationUpdates"
            }.hookAll {
                intercept {
                    deliverSingleSpoofToListenerIfNeeded(args)
                    null
                }
            }

            method {
                name = "requestSingleUpdate"
            }.hookAll {
                intercept {
                    deliverSingleSpoofToListenerIfNeeded(args)
                    null
                }
            }

            // Swallow raw GNSS satellite / measurement / navigation callbacks
            listOf(
                "registerGnssStatusCallback",
                "registerGnssMeasurementsCallback",
                "registerGnssNavigationMessageCallback"
            ).forEach { methodName ->
                method {
                    name = methodName
                }.hookAll {
                    intercept(true)
                }
            }
        }
    }

    private fun deliverSingleSpoofToListenerIfNeeded(args: Array<Any?>) {
        if (config.mode != LocationSpoofMode.SPOOF) return
        val listener = args.firstOrNull { it is LocationListener } as? LocationListener ?: return
        val provider = args.firstOrNull { it is String } as? String
        val executor = args.firstOrNull { it is Executor } as? Executor
        val looper = args.firstOrNull { it is Looper } as? Looper
        val fakeLoc = createSpoofLocation(provider)

        val deliver = Runnable {
            try {
                listener.onLocationChanged(fakeLoc)
            } catch (_: Throwable) {
                // Ignore host callback exceptions
            }
        }
        if (executor != null) {
            executor.execute(deliver)
        } else {
            Handler(looper ?: Looper.getMainLooper()).post(deliver)
        }
    }

    private fun hookLocationObject() {
        Location::class.resolve().optional().apply {
            // Always hide mock-location flags regardless of mode
            firstMethodOrNull {
                name = "isMock"
                emptyParameters()
            }?.hook {
                intercept(false)
            }

            firstMethodOrNull {
                name = "isFromMockProvider"
                emptyParameters()
            }?.hook {
                intercept(false)
            }

            // Strip nested real Location objects sometimes embedded in Location.extras by GMS/AOSP
            firstMethodOrNull {
                name = "getExtras"
                emptyParameters()
            }?.hook {
                after {
                    val extras = result<android.os.Bundle?>() ?: return@after
                    if (extras.containsKey("noGPSLocation") || extras.containsKey("coarseLocation")) {
                        val cleaned = android.os.Bundle(extras).apply {
                            remove("noGPSLocation")
                            remove("coarseLocation")
                        }
                        result = cleaned
                    }
                }
            }

            if (config.mode == LocationSpoofMode.SPOOF) {
                firstMethodOrNull {
                    name = "getLatitude"
                    emptyParameters()
                }?.hook {
                    intercept {
                        coordsFor(instance()).first
                    }
                }

                firstMethodOrNull {
                    name = "getLongitude"
                    emptyParameters()
                }?.hook {
                    intercept {
                        coordsFor(instance()).second
                    }
                }

                firstMethodOrNull {
                    name = "getAltitude"
                    emptyParameters()
                }?.hook {
                    intercept(config.altitude)
                }

                firstMethodOrNull {
                    name = "getAccuracy"
                    emptyParameters()
                }?.hook {
                    intercept(config.accuracyMeters)
                }

                firstMethodOrNull {
                    name = "getSpeed"
                    emptyParameters()
                }?.hook {
                    intercept(0f)
                }

                firstMethodOrNull {
                    name = "getBearing"
                    emptyParameters()
                }?.hook {
                    intercept(0f)
                }
            }
        }
    }

    private fun hookGmsLocationResultIfPresent() {
        if (config.mode != LocationSpoofMode.EMPTY) return
        val resultClass = "com.google.android.gms.location.LocationResult".toClassOrNull() ?: return
        resultClass.resolve().optional().apply {
            firstMethodOrNull {
                name = "getLastLocation"
                emptyParameters()
            }?.hook {
                intercept(null)
            }

            firstMethodOrNull {
                name = "getLocations"
                emptyParameters()
            }?.hook {
                intercept(emptyList<Location>())
            }
        }
    }
}
