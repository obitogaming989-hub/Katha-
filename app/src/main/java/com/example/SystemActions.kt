package com.example

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure Android SDK system actions: Flashlight, Battery, Time/Date, App Launcher, and Phone Calls.
 * Zero Google Play Services or Firebase dependencies.
 */
object SystemActions {

    private var cameraIdWithFlash: String? = null

    fun setFlashlight(context: Context, enable: Boolean): String {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return "Camera service is not available on this device."

        return try {
            val id = cameraIdWithFlash ?: findFlashCameraId(cameraManager).also {
                cameraIdWithFlash = it
            }
            if (id == null) {
                return "This phone does not have a flashlight available."
            }
            cameraManager.setTorchMode(id, enable)
            if (enable) "Flashlight turned on." else "Flashlight turned off."
        } catch (e: Exception) {
            "Could not control flashlight: ${e.message ?: "unknown error"}"
        }
    }

    private fun findFlashCameraId(cameraManager: CameraManager): String? {
        val ids = cameraManager.cameraIdList
        // Prefer back-facing camera with flash
        for (id in ids) {
            val chars = cameraManager.getCameraCharacteristics(id)
            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val lensFacing = chars.get(CameraCharacteristics.LENS_FACING)
            if (hasFlash && lensFacing == CameraCharacteristics.LENS_FACING_BACK) {
                return id
            }
        }
        // Fallback to any camera with flash
        for (id in ids) {
            val chars = cameraManager.getCameraCharacteristics(id)
            if (chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) {
                return id
            }
        }
        return null
    }

    fun getBatteryReply(context: Context, useBangla: Boolean): String {
        val intentFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val statusIntent = context.registerReceiver(null, intentFilter)
        val level = statusIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = statusIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = statusIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val pct = if (level >= 0 && scale > 0) {
            ((level * 100f) / scale).toInt()
        } else {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        }

        if (pct < 0) {
            return if (useBangla) {
                "দুঃখিত, ব্যাটারির তথ্য পাওয়া যায়নি।"
            } else {
                "Sorry, I could not read the battery level."
            }
        }

        return if (useBangla) {
            val chargeText = if (isCharging) " এবং চার্জ হচ্ছে" else ""
            "আপনার ব্যাটারি এখন $pct%$chargeText।"
        } else {
            val chargeText = if (isCharging) " and charging" else ""
            "Battery is at $pct%$chargeText."
        }
    }

    fun getTimeReply(useBangla: Boolean): String {
        val sdf = SimpleDateFormat("hh:mm a", Locale.US)
        val time = sdf.format(Date())
        return if (useBangla) {
            "এখন সময় $time।"
        } else {
            "It is $time."
        }
    }

    fun getDateReply(useBangla: Boolean): String {
        val sdf = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.US)
        val date = sdf.format(Date())
        return if (useBangla) {
            "আজকের তারিখ হলো $date।"
        } else {
            "Today is $date."
        }
    }

    /**
     * Resolves a phone number directly OR searches Contacts by display name.
     */
    fun resolvePhoneNumber(context: Context, rawTarget: String, hasContactsPermission: Boolean): String? {
        val cleaned = rawTarget.trim()
        val digitsOnly = cleaned.replace(Regex("[\\s\\-()]+"), "")
        if (digitsOnly.matches(Regex("^\\+?[0-9*#]{3,}$"))) {
            return digitsOnly
        }
        if (!hasContactsPermission) return null

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val selectionArgs = arrayOf("%$cleaned%")

        return try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val numberIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    if (numberIdx >= 0) cursor.getString(numberIdx)?.trim() else null
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun placeCall(context: Context, phoneNumber: String, useDirectCall: Boolean): Boolean {
        val action = if (useDirectCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:$phoneNumber")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Finds and launches any installed app by its label (English, Bangla alias, or fuzzy match).
     */
    fun openAppByName(context: Context, rawAppName: String): String {
        val normalizedQuery = normalizeAppAlias(rawAppName.trim().lowercase(Locale.ROOT))

        // Direct system intents for Camera & Settings reliability across OEMs
        if (normalizedQuery == "camera") {
            val camIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (camIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(camIntent)
                return "Opening Camera."
            }
        }
        if (normalizedQuery == "settings") {
            val settingsIntent = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(settingsIntent)
            return "Opening Settings."
        }

        val pm: PackageManager = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = pm.queryIntentActivities(mainIntent, 0)
        val compactQuery = normalizedQuery.replace(" ", "")

        var exactMatchPackage: String? = null
        var exactMatchLabel: String? = null
        var partialMatchPackage: String? = null
        var partialMatchLabel: String? = null

        for (info in apps) {
            val label = info.loadLabel(pm).toString()
            val labelLower = label.lowercase(Locale.ROOT)
            val labelCompact = labelLower.replace(" ", "")
            val pkg = info.activityInfo.packageName

            if (labelLower == normalizedQuery || labelCompact == compactQuery) {
                exactMatchPackage = pkg
                exactMatchLabel = label
                break
            }
            if (partialMatchPackage == null &&
                (labelLower.contains(normalizedQuery) || labelCompact.contains(compactQuery))
            ) {
                partialMatchPackage = pkg
                partialMatchLabel = label
            }
        }

        val chosenPkg = exactMatchPackage ?: partialMatchPackage
        val chosenLabel = exactMatchLabel ?: partialMatchLabel

        if (chosenPkg != null) {
            val launchIntent = pm.getLaunchIntentForPackage(chosenPkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launchIntent != null) {
                return try {
                    context.startActivity(launchIntent)
                    "Opening $chosenLabel."
                } catch (_: Exception) {
                    "Could not open $chosenLabel."
                }
            }
        }

        return "I could not find an app named \"$rawAppName\"."
    }

    private fun normalizeAppAlias(query: String): String {
        return when (query) {
            "ক্যামেরা", "cam" -> "camera"
            "হোয়াটসঅ্যাপ", "হোয়াটসঅ্যাপ", "what's app", "whats app" -> "whatsapp"
            "ইউটিউব", "you tube" -> "youtube"
            "ফেসবুক", "face book" -> "facebook"
            "ফ্রি ফায়ার", "ফ্রি ফায়ার", "freefire" -> "free fire"
            "সেটিংস", "setting" -> "settings"
            "গ্যালারি", "গ্যালারী" -> "gallery"
            "ক্যালকুলেটর" -> "calculator"
            "ক্রোম" -> "chrome"
            "ফোন", "ডায়ালার" -> "phone"
            "মেসেজ", "ম্যাসেজ" -> "messages"
            else -> query
        }
    }
}
