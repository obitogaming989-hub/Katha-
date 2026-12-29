package com.example

import java.util.Locale

sealed class VoiceCommand {
    data class Call(val target: String) : VoiceCommand()
    data class Flashlight(val turnOn: Boolean) : VoiceCommand()
    data class OpenApp(val appName: String) : VoiceCommand()
    data object ScrollDown : VoiceCommand()
    data object ScrollUp : VoiceCommand()
    data object GoBack : VoiceCommand()
    data object GoHome : VoiceCommand()
    data object OpenNotifications : VoiceCommand()
    data object TellTime : VoiceCommand()
    data object TellDate : VoiceCommand()
    data object TellBattery : VoiceCommand()
    data object ShowHelp : VoiceCommand()
    data class AskGemini(val prompt: String) : VoiceCommand()
}

/**
 * Fast, offline command parser supporting English, Bangla Unicode, and romanized Banglish.
 */
object CommandParser {

    fun parse(rawInput: String): VoiceCommand {
        val original = rawInput.trim()
        val lower = original.lowercase(Locale.ROOT)
            .replace(Regex("[?!.,।]+$"), "")
            .trim()

        // Flashlight ON / OFF
        if (matchesFlashOff(lower)) return VoiceCommand.Flashlight(turnOn = false)
        if (matchesFlashOn(lower)) return VoiceCommand.Flashlight(turnOn = true)

        // Scroll Down / Up
        if (matchesScrollDown(lower)) return VoiceCommand.ScrollDown
        if (matchesScrollUp(lower)) return VoiceCommand.ScrollUp

        // Global navigation actions
        if (matchesNotifications(lower)) return VoiceCommand.OpenNotifications
        if (matchesBack(lower)) return VoiceCommand.GoBack
        if (matchesHome(lower)) return VoiceCommand.GoHome

        // Time / Date / Battery
        if (matchesBattery(lower)) return VoiceCommand.TellBattery
        if (matchesTime(lower)) return VoiceCommand.TellTime
        if (matchesDate(lower)) return VoiceCommand.TellDate

        // Help
        if (matchesHelp(lower)) return VoiceCommand.ShowHelp

        // Call [name/number]
        extractCallTarget(original, lower)?.let { target ->
            if (target.isNotBlank()) return VoiceCommand.Call(target)
        }

        // Open [app name]
        extractAppName(original, lower)?.let { appName ->
            if (appName.isNotBlank()) return VoiceCommand.OpenApp(appName)
        }

        // Everything else goes to Gemini AI
        return VoiceCommand.AskGemini(original)
    }

    fun isBangla(text: String): Boolean {
        return text.any { it in '\u0980'..'\u09FF' }
    }

    private fun matchesFlashOn(s: String): Boolean {
        val keys = listOf(
            "flash on", "flashlight on", "torch on", "light on",
            "turn on flash", "turn on flashlight", "turn on torch", "turn on light",
            "flash jalo", "torch jalo", "light jalo", "flash chalu", "torch chalu",
            "ফ্ল্যাশ অন", "টর্চ অন", "লাইট অন", "টর্চ জ্বালাও", "ফ্ল্যাশ জ্বালাও",
            "লাইট জ্বালাও", "টর্চ চালু", "ফ্ল্যাশ চালু"
        )
        return keys.any { s.contains(it) }
    }

    private fun matchesFlashOff(s: String): Boolean {
        val keys = listOf(
            "flash off", "flashlight off", "torch off", "light off",
            "turn off flash", "turn off flashlight", "turn off torch", "turn off light",
            "flash bondho", "torch bondho", "light bondho", "flash nibhao", "torch nibhao",
            "ফ্ল্যাশ অফ", "টর্চ অফ", "লাইট অফ", "টর্চ বন্ধ", "ফ্ল্যাশ বন্ধ",
            "লাইট বন্ধ", "টর্চ নিভাও", "লাইট নিভাও"
        )
        return keys.any { s.contains(it) }
    }

    private fun matchesScrollDown(s: String): Boolean {
        val keys = listOf(
            "scroll down", "swipe down", "go down", "page down",
            "niche scroll", "niche jao", "niche namao", "nich e jao",
            "নিচে স্ক্রল", "নিচে যাও", "নিচে নামাও", "নিচের দিকে যাও", "স্ক্রল ডাউন"
        )
        return keys.any { s.contains(it) }
    }

    private fun matchesScrollUp(s: String): Boolean {
        val keys = listOf(
            "scroll up", "swipe up", "go up", "page up",
            "upore scroll", "upore jao", "upore uthao", "upor e jao",
            "উপরে স্ক্রল", "উপরে যাও", "উপরে ওঠাও", "উপরের দিকে যাও", "স্ক্রল আপ"
        )
        return keys.any { s.contains(it) }
    }

    private fun matchesBack(s: String): Boolean {
        val exact = listOf(
            "go back", "back", "navigate back", "press back",
            "piche jao", "back koro", "fire jao",
            "ফিরে যাও", "ব্যাক", "পিছনে যাও", "ব্যাক করো"
        )
        return exact.any { s == it || s.startsWith("$it ") }
    }

    private fun matchesHome(s: String): Boolean {
        val exact = listOf(
            "go home", "home", "go to home", "home screen", "press home",
            "home e jao", "home screen e jao",
            "হোমে যাও", "হোম", "হোম স্ক্রিন", "হোম স্ক্রিনে যাও"
        )
        return exact.any { s == it || s.startsWith("$it ") }
    }

    private fun matchesNotifications(s: String): Boolean {
        val keys = listOf(
            "open notifications", "open notification", "show notifications",
            "show notification", "notifications", "notification bar",
            "notification panel", "notification kholo", "notification dekhao",
            "নোটিফিকেশন", "নোটিফিকেশন খোলো", "নোটিফিকেশন দেখাও"
        )
        return keys.any { s.contains(it) }
    }

    private fun matchesTime(s: String): Boolean {
        val keys = listOf(
            "what time is it", "what's the time", "whats the time", "tell me the time",
            "current time", "time now", "time please",
            "koyta baje", "koita baje", "somoy koto", "shomoy koto", "ekhon koyta",
            "কয়টা বাজে", "কয়টা বাজে", "সময় কত", "সময় কত", "এখন কয়টা", "এখন কয়টা"
        )
        return s == "time" || keys.any { s.contains(it) }
    }

    private fun matchesDate(s: String): Boolean {
        val keys = listOf(
            "what is the date", "what's the date", "whats the date", "today's date",
            "todays date", "tell me the date", "what day is today", "current date",
            "ajker tarikh", "tarikh koto", "ajke ki bar", "aj ki bar",
            "আজকের তারিখ", "তারিখ কত", "আজ কি তারিখ", "আজকে কি বার", "আজ কি বার"
        )
        return s == "date" || keys.any { s.contains(it) }
    }

    private fun matchesBattery(s: String): Boolean {
        val keys = listOf(
            "battery koto", "battery", "battery level", "battery percentage",
            "how much battery", "charge koto", "phone charge",
            "ব্যাটারি কত", "চার্জ কত", "ব্যাটারি", "ফোনে চার্জ কত"
        )
        return keys.any { s.contains(it) }
    }

    private fun matchesHelp(s: String): Boolean {
        val exact = listOf("help", "commands", "what can you do", "সাহায্য", "কি কি পারো", "কমান্ড")
        return exact.any { s == it }
    }

    private fun extractCallTarget(original: String, lower: String): String? {
        val prefixes = listOf(
            "please call ", "call ", "dial ", "phone ",
            "কল করো ", "কল দাও ", "কল ", "ফোন করো ", "ফোন দাও "
        )
        for (prefix in prefixes) {
            if (lower.startsWith(prefix)) {
                return original.substring(prefix.length).trim()
                    .removeSuffix("ke").removeSuffix("কে").trim()
            }
        }
        val suffixes = listOf(" ke call koro", " call koro", " ke phone koro", " কে কল করো", " কে ফোন করো", " কল করো")
        for (suffix in suffixes) {
            if (lower.endsWith(suffix)) {
                return original.substring(0, original.length - suffix.length).trim()
            }
        }
        return null
    }

    private fun extractAppName(original: String, lower: String): String? {
        val prefixes = listOf(
            "please open ", "open the ", "open ", "launch ", "start ",
            "ওপেন করো ", "ওপেন ", "খোলো ", "চালু করো "
        )
        for (prefix in prefixes) {
            if (lower.startsWith(prefix)) {
                return original.substring(prefix.length).trim()
                    .removeSuffix("app").removeSuffix("অ্যাপ").trim()
            }
        }
        val suffixes = listOf(" open koro", " kholo", " chalu koro", " ওপেন করো", " খোলো", " চালু করো")
        for (suffix in suffixes) {
            if (lower.endsWith(suffix)) {
                return original.substring(0, original.length - suffix.length).trim()
            }
        }
        return null
    }
}
