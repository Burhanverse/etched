// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.DownloadRecord
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Off-main-thread flat-file persistence for recorded downloads (`filesDir/downloads.json`).
 */
class DownloadStore(filesDir: File) {
    private val file = File(filesDir, "downloads.json")

    fun readDownloads(): List<DownloadRecord> {
        if (!file.isFile) return emptyList()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val out = ArrayList<DownloadRecord>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    DownloadRecord(
                        id = o.getString("id"),
                        fileName = o.getString("fileName"),
                        url = o.getString("url"),
                        bytesTotal = o.optLong("bytesTotal", 0L),
                        completed = o.optBoolean("completed", true),
                    ),
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun writeDownloads(records: List<DownloadRecord>) {
        val capped = records.takeLast(MAX_DOWNLOADS)
        val arr = JSONArray()
        for (r in capped) {
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("fileName", r.fileName)
                    put("url", r.url)
                    put("bytesTotal", r.bytesTotal)
                    put("completed", r.completed)
                },
            )
        }
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(arr.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(arr.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        private const val MAX_DOWNLOADS = 100
    }
}
