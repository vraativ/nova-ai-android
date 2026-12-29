package com.novaai.assistant.memory

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.novaai.assistant.core.MemoryFact
import com.novaai.assistant.core.TranscriptMessage

class NovaMemoryDb(context: Context) : SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
        db.rawQuery("PRAGMA busy_timeout = 3000", null).use { it.moveToFirst() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS facts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                fact_key TEXT NOT NULL UNIQUE,
                fact_value TEXT NOT NULL,
                updated_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS turns (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                created_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    /**
     * Saves a user fact after passing SecretGuard checks.
     * Returns Pair(saved, message).
     */
    fun saveFact(key: String, value: String): Pair<Boolean, String> {
        val cleanKey = key.trim().take(80)
        val cleanValue = value.trim().take(500)
        if (cleanKey.isEmpty() || cleanValue.isEmpty()) {
            return false to "Key and value cannot be empty."
        }
        if (SecretGuard.isSensitive(cleanKey, cleanValue)) {
            return false to "Blocked by SecretGuard: sensitive info (OTP/PIN/API key/card) is never stored."
        }
        val values = ContentValues().apply {
            put("fact_key", cleanKey)
            put("fact_value", SecretGuard.redact(cleanValue))
            put("updated_at_ms", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("facts", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        return true to "Saved '$cleanKey'."
    }

    fun deleteFact(id: Long) {
        writableDatabase.delete("facts", "id = ?", arrayOf(id.toString()))
    }

    fun listFacts(query: String = ""): List<MemoryFact> {
        val result = mutableListOf<MemoryFact>()
        val trimmed = query.trim()
        val cursor = if (trimmed.isEmpty()) {
            readableDatabase.rawQuery(
                "SELECT id, fact_key, fact_value, updated_at_ms FROM facts ORDER BY updated_at_ms DESC LIMIT 200",
                null
            )
        } else {
            val like = "%$trimmed%"
            readableDatabase.rawQuery(
                "SELECT id, fact_key, fact_value, updated_at_ms FROM facts WHERE fact_key LIKE ? OR fact_value LIKE ? ORDER BY updated_at_ms DESC LIMIT 200",
                arrayOf(like, like)
            )
        }
        cursor.use {
            while (it.moveToNext()) {
                result.add(
                    MemoryFact(
                        id = it.getLong(0),
                        key = it.getString(1),
                        value = it.getString(2),
                        updatedAtMs = it.getLong(3)
                    )
                )
            }
        }
        return result
    }

    fun appendTurn(role: String, text: String) {
        val clean = SecretGuard.redact(text.trim()).take(1000)
        if (clean.isEmpty()) return
        val values = ContentValues().apply {
            put("role", role)
            put("content", clean)
            put("created_at_ms", System.currentTimeMillis())
        }
        writableDatabase.insert("turns", null, values)
        // Keep table compact
        writableDatabase.execSQL(
            "DELETE FROM turns WHERE id NOT IN (SELECT id FROM turns ORDER BY id DESC LIMIT 120)"
        )
    }

    fun recentTurns(limit: Int = 6): List<TranscriptMessage> {
        val out = mutableListOf<TranscriptMessage>()
        readableDatabase.rawQuery(
            "SELECT id, role, content, created_at_ms FROM turns ORDER BY id DESC LIMIT ?",
            arrayOf(limit.coerceIn(1, 50).toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    TranscriptMessage(
                        id = c.getLong(0),
                        role = c.getString(1),
                        text = c.getString(2),
                        timestampMs = c.getLong(3)
                    )
                )
            }
        }
        return out.reversed()
    }

    fun clearTurns() {
        writableDatabase.delete("turns", null, null)
    }

    fun buildContextSnippet(maxFacts: Int = 12, maxTurns: Int = 6): String {
        val facts = listFacts().take(maxFacts)
        val turns = recentTurns(maxTurns)
        return buildString {
            if (facts.isNotEmpty()) {
                appendLine("Saved user memory facts:")
                facts.forEach { appendLine("- ${it.key}: ${it.value}") }
            }
            if (turns.isNotEmpty()) {
                appendLine("Recent conversation context:")
                turns.forEach { appendLine("${it.role}: ${it.text}") }
            }
        }.trim()
    }

    companion object {
        private const val DB_NAME = "nova_memory.db"
        private const val DB_VERSION = 1
    }
}
