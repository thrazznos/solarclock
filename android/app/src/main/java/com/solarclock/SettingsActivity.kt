package com.solarclock

import android.app.Activity
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import android.content.pm.PackageManager
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : Activity() {
    private val locationRequestCode = 1701
    private lateinit var latitudeField: EditText
    private lateinit var longitudeField: EditText
    private lateinit var sunriseField: EditText
    private lateinit var sunsetField: EditText
    private lateinit var use24HourSwitch: Switch
    private var locationManager: LocationManager? = null
    private var pendingLocationListener: LocationListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = SolarClockSettings.read(this)
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(28), dp(24), dp(28))
            setBackgroundColor(0xFF0B1120.toInt())
        }

        content.addView(TextView(this).apply {
            text = "SOLAR CLOCK"
            textSize = 12f
            letterSpacing = 0.18f
            setTextColor(0xFFD5AD78.toInt())
        })
        content.addView(TextView(this).apply {
            text = "Widget settings"
            textSize = 28f
            setTextColor(0xFFF7F4EB.toInt())
            setPadding(0, dp(6), 0, dp(6))
        })
        content.addView(TextView(this).apply {
            text = "Set your coordinates and the solar clock times that sunrise and sunset should reach."
            textSize = 14f
            setTextColor(0xFF9DA7BD.toInt())
        })

        content.addView(Button(this).apply {
            text = "Use current location"
            isAllCaps = false
            setTextColor(0xFFF7F4EB.toInt())
            setBackgroundColor(0xFF253147.toInt())
            setOnClickListener { requestCurrentLocation() }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(48),
        ).apply {
            topMargin = dp(18)
        })

        latitudeField = addField(
            content,
            "Latitude",
            settings.latitude.toString(),
            InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL or
                InputType.TYPE_NUMBER_FLAG_SIGNED,
            ::dp,
        )
        longitudeField = addField(
            content,
            "Longitude",
            settings.longitude.toString(),
            InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL or
                InputType.TYPE_NUMBER_FLAG_SIGNED,
            ::dp,
        )
        sunriseField = addField(
            content,
            "Solar sunrise target (HH:mm)",
            formatTarget(settings.sunriseTarget),
            InputType.TYPE_CLASS_TEXT,
            ::dp,
        )
        sunsetField = addField(
            content,
            "Solar sunset target (HH:mm)",
            formatTarget(settings.sunsetTarget),
            InputType.TYPE_CLASS_TEXT,
            ::dp,
        )

        content.addView(TextView(this).apply {
            text = "Clock format"
            textSize = 13f
            setTextColor(0xFFC5CAD5.toInt())
            setPadding(0, dp(18), 0, dp(6))
        })
        use24HourSwitch = Switch(this).apply {
            text = "Use 24-hour time"
            isChecked = settings.use24HourTime
            textSize = 14f
            setTextColor(0xFFF7F4EB.toInt())
        }
        content.addView(use24HourSwitch)

        content.addView(TextView(this).apply {
            text = "Example: 47.6062, -122.3321 for Seattle. The widget uses your device timezone."
            textSize = 12f
            setTextColor(0xFF7F899D.toInt())
            setPadding(0, dp(4), 0, dp(18))
        })

        content.addView(Button(this).apply {
            text = "Save settings"
            isAllCaps = false
            setTextColor(0xFF101725.toInt())
            setBackgroundColor(0xFFD5AD78.toInt())
            setOnClickListener { saveSettings() }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(50),
        ))

        val scrollView = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
        setContentView(scrollView)
    }

    private fun addField(
        parent: LinearLayout,
        label: String,
        value: String,
        inputType: Int,
        dp: (Int) -> Int,
    ): EditText {
        parent.addView(TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(0xFFC5CAD5.toInt())
            setPadding(0, dp(18), 0, dp(6))
        })
        return EditText(this).apply {
            setText(value)
            this.inputType = inputType
            textSize = 16f
            setSingleLine(true)
            setTextColor(0xFFF7F4EB.toInt())
            setHintTextColor(0xFF7F899D.toInt())
            setPadding(dp(12), dp(10), dp(12), dp(10))
            backgroundTintList = android.content.res.ColorStateList.valueOf(0xFFD5AD78.toInt())
            gravity = Gravity.CENTER_VERTICAL
            parent.addView(
                this,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(48),
                ),
            )
        }
    }

    private fun saveSettings() {
        val latitude = latitudeField.text.toString().toDoubleOrNull()
        val longitude = longitudeField.text.toString().toDoubleOrNull()
        val sunrise = parseTarget(sunriseField.text.toString())
        val sunset = parseTarget(sunsetField.text.toString())

        if (
            latitude == null || longitude == null ||
            latitude !in -90.0..90.0 || longitude !in -180.0..180.0
        ) {
            showError("Enter valid coordinates.")
            return
        }
        if (sunrise == null || sunset == null || sunrise >= sunset) {
            showError("Use valid 24-hour times, with sunrise earlier than sunset.")
            return
        }

        SolarClockSettings.write(
            this,
            latitude,
            longitude,
            sunrise,
            sunset,
            use24HourSwitch.isChecked,
        )
        SolarClockWidgetProvider.updateAll(this)
        finish()
    }

    private fun requestCurrentLocation() {
        val hasLocationPermission =
            checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        if (!hasLocationPermission) {
            requestPermissions(
                arrayOf(
                    android.Manifest.permission.ACCESS_COARSE_LOCATION,
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                ),
                locationRequestCode,
            )
            return
        }

        val locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        val availableProviders = locationManager.getProviders(true)
        val provider = listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER,
        ).firstOrNull { it in availableProviders }
        if (provider == null) {
            showError("No location provider is enabled. Enter coordinates manually.")
            return
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                locationManager.getCurrentLocation(
                    provider,
                    CancellationSignal(),
                    mainExecutor,
                ) { location ->
                    if (location == null) {
                        showError("Location unavailable. Enter coordinates manually.")
                    } else {
                        applyLocation(location)
                    }
                }
            } else {
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        locationManager.removeUpdates(this)
                        pendingLocationListener = null
                        this@SettingsActivity.locationManager = null
                        applyLocation(location)
                    }

                    override fun onStatusChanged(
                        provider: String?,
                        status: Int,
                        extras: Bundle?,
                    ) = Unit

                    override fun onProviderEnabled(provider: String) = Unit
                    override fun onProviderDisabled(provider: String) = Unit
                }
                this.locationManager = locationManager
                pendingLocationListener = listener
                locationManager.requestLocationUpdates(
                    provider,
                    0L,
                    0f,
                    listener,
                    Looper.getMainLooper(),
                )
            }
        } catch (_: SecurityException) {
            showError("Location permission is required. Enter coordinates manually.")
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == locationRequestCode) {
            if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
                requestCurrentLocation()
            } else {
                showError("Location permission denied. Enter coordinates manually.")
            }
        }
    }

    private fun applyLocation(location: Location) {
        latitudeField.setText(location.latitude.toString())
        longitudeField.setText(location.longitude.toString())
        Toast.makeText(this, "Coordinates filled in. Tap Save settings.", Toast.LENGTH_LONG).show()
    }

    override fun onStop() {
        val listener = pendingLocationListener
        val manager = locationManager
        if (listener != null && manager != null) {
            val hasLocationPermission =
                checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED ||
                    checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
            if (hasLocationPermission) manager.removeUpdates(listener)
            pendingLocationListener = null
            locationManager = null
        }
        super.onStop()
    }

    private fun showError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun parseTarget(value: String): Int? {
        val match = Regex("""^([01]\d|2[0-3]):([0-5]\d)$""").matchEntire(value)
            ?: return null
        return match.groupValues[1].toInt() * 60 + match.groupValues[2].toInt()
    }

    private fun formatTarget(minutes: Int) =
        "%02d:%02d".format(minutes / 60, minutes % 60)
}
