package com.fallahibagaskara.museswitcher

import org.json.JSONObject
import java.io.File

/**
 * JSON store files with a safety net. Every write keeps the previous
 * good file as <name>.bak; a file that no longer parses is quarantined
 * to <name>.unreadable-<timestamp> (never silently dropped) and the
 * .bak is restored in its place. Pure java.io + org.json so JVM unit
 * tests cover the corruption paths.
 */
object StoreFiles {

    fun readJson(dir: File, name: String): JSONObject? {
        val file = File(dir, name)
        if (!file.exists()) return readBackup(dir, name)
        parse(file)?.let { return it }
        quarantine(file)
        return readBackup(dir, name)
    }

    private fun readBackup(dir: File, name: String): JSONObject? {
        val backup = File(dir, "$name.bak")
        if (!backup.exists()) return null
        val parsed = parse(backup)
        if (parsed == null) {
            quarantine(backup)
            return null
        }
        // Restore the backup as the live file so the next write's .bak
        // rotation starts from known-good content again.
        try { backup.copyTo(File(dir, name), overwrite = true) }
        catch (e: Exception) { /* parsed copy still returned */ }
        return parsed
    }

    private fun parse(file: File): JSONObject? = try {
        val text = file.readText()
        if (text.isBlank()) null else JSONObject(text)
    } catch (e: Exception) {
        null
    }

    private fun quarantine(file: File) {
        try {
            val stamp = System.currentTimeMillis()
            val target = File(file.parentFile, "${file.name}.unreadable-$stamp")
            if (!file.renameTo(target)) {
                file.copyTo(target, overwrite = true)
                file.delete()
            }
        } catch (e: Exception) {
            // Quarantine is best-effort; losing the rename must not
            // crash startup or block the backup restore.
        }
    }

    fun writeJson(dir: File, name: String, value: JSONObject) =
        writeAtomic(dir, File(dir, name), value.toString())

    /**
     * Temp file + rename, keeping the previous file as .bak first.
     * The previous file is only rotated into .bak when it still
     * parses, so a corrupt live file never overwrites a good backup.
     */
    fun writeAtomic(dir: File, file: File, text: String) {
        try {
            dir.mkdirs()
            val tmp = File(dir, file.name + ".tmp")
            tmp.writeText(text)
            if (file.exists() && parse(file) != null) {
                try { file.copyTo(File(dir, file.name + ".bak"), overwrite = true) }
                catch (e: Exception) { /* backup is best-effort */ }
            }
            if (!tmp.renameTo(file)) {
                file.writeText(text)
                tmp.delete()
            }
        } catch (e: Exception) {
            // A failed save must never crash the UI; the next mutation retries.
        }
    }
}
