package com.madmax.player.testing

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import com.madmax.player.BuildConfig
import com.madmax.player.core.testing.DeviceChecklistParser
import com.madmax.player.core.testing.DeviceTestResult
import com.madmax.player.core.testing.DeviceTestStatus
import org.json.JSONObject

/**
 * Persists real-device test results per device fingerprint in a dedicated SharedPreferences file
 * so results survive app restarts/updates, never touch user audio settings, and keep separate
 * histories across phones.
 */
object DeviceTestStore {

    private const val PREFS_NAME = "madmax_device_testing"
    private const val ASSET_FILE = "device_testing_checklist.md"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun keyFor(fingerprint: String): String = "results_$fingerprint"

    fun loadCatalog(context: Context): DeviceChecklistParser.Catalog {
        val text = context.assets.open(ASSET_FILE).bufferedReader(Charsets.UTF_8).use { it.readText() }
        return DeviceChecklistParser.parse(text)
    }

    fun loadResults(context: Context, fingerprint: String = DeviceInfoCollector.fingerprint()): Map<String, DeviceTestResult> {
        val raw = prefs(context).getString(keyFor(fingerprint), null) ?: return emptyMap()
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val out = LinkedHashMap<String, DeviceTestResult>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val item = obj.optJSONObject(id) ?: continue
            val status = runCatching { DeviceTestStatus.valueOf(item.optString("status")) }
                .getOrDefault(DeviceTestStatus.NOT_TESTED)
            out[id] = DeviceTestResult(
                    testCaseId = id,
                    deviceFingerprint = fingerprint,
                    status = status,
                    actualResult = item.optString("actual"),
                    notes = item.optString("notes"),
                    testedAtMs = item.optLong("testedAtMs"),
                    appVersion = item.optString("appVersion"),
                    androidVersion = item.optString("androidVersion")
            )
        }
        return out
    }

    fun saveResult(
            context: Context,
            testCaseId: String,
            status: DeviceTestStatus,
            actualResult: String,
            notes: String,
            fingerprint: String = DeviceInfoCollector.fingerprint()
    ): Map<String, DeviceTestResult> {
        val current = loadResults(context, fingerprint).toMutableMap()
        if (status == DeviceTestStatus.NOT_TESTED && actualResult.isBlank() && notes.isBlank()) {
            current.remove(testCaseId)
        } else {
            current[testCaseId] = DeviceTestResult(
                    testCaseId = testCaseId,
                    deviceFingerprint = fingerprint,
                    status = status,
                    actualResult = actualResult.trim(),
                    notes = notes.trim(),
                    testedAtMs = System.currentTimeMillis(),
                    appVersion = BuildConfig.VERSION_NAME,
                    androidVersion = Build.VERSION.RELEASE.orEmpty()
            )
        }
        writeAll(context, fingerprint, current)
        return current
    }

    fun resetResults(context: Context, fingerprint: String = DeviceInfoCollector.fingerprint()) {
        prefs(context).edit { remove(keyFor(fingerprint)) }
    }

    private fun writeAll(context: Context, fingerprint: String, results: Map<String, DeviceTestResult>) {
        val root = JSONObject()
        for ((id, r) in results) {
            root.put(id, JSONObject().apply {
                put("status", r.status.name)
                put("actual", r.actualResult)
                put("notes", r.notes)
                put("testedAtMs", r.testedAtMs)
                put("appVersion", r.appVersion)
                put("androidVersion", r.androidVersion)
            })
        }
        prefs(context).edit { putString(keyFor(fingerprint), root.toString()) }
    }
}
