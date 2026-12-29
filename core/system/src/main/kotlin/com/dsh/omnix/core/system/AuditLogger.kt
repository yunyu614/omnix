package com.dsh.omnix.core.system

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class AuditEntry(
    val timestamp: Long,
    val category: String,
    val action: String,
    val target: String,
    val ok: Boolean,
    val privilege: String,
    val summary: String
)

object AuditLogger {

    private const val FILE_NAME = "omnix_audit.jsonl"
    private const val MAX_ENTRIES = 300
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun log(
        context: Context,
        category: String,
        action: String,
        target: String,
        ok: Boolean,
        summary: String
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(context.filesDir, FILE_NAME)
            val entry = AuditEntry(
                timestamp = System.currentTimeMillis(),
                category = category,
                action = action,
                target = target,
                ok = ok,
                privilege = PrivilegeManager.state.value.mode.name,
                summary = summary.take(240)
            )
            file.appendText(json.encodeToString(entry) + "\n")
            val lines = file.readLines()
            if (lines.size > MAX_ENTRIES) {
                file.writeText(lines.takeLast(MAX_ENTRIES).joinToString("\n") + "\n")
            }
        }
    }

    suspend fun readAll(context: Context): List<AuditEntry> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.exists()) return@runCatching emptyList()
            file.readLines()
                .mapNotNull { line -> runCatching { json.decodeFromString<AuditEntry>(line) }.getOrNull() }
                .reversed()
        }.getOrDefault(emptyList())
    }

    suspend fun clear(context: Context) = withContext(Dispatchers.IO) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
    }
}
