package nl.frankkie.commodorephonelabs.qr

import android.content.Context
import androidx.core.content.edit
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

data class QrHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val content: String,
    val scannedAtMillis: Long
) {
    val parsedContent: ParsedQrContent
        get() = QrContentParser.parse(content)
}

object QrHistoryFormatter {
    private val dateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss")

    fun formatTimestamp(
        epochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        return Instant.ofEpochMilli(epochMillis)
            .atZone(zoneId)
            .format(dateTimeFormatter)
    }
}

object QrHistoryCodec {

    fun encode(entries: List<QrHistoryEntry>): String {
        val sb = StringBuilder()
        sb.append('[')
        entries.forEachIndexed { index, entry ->
            if (index > 0) sb.append(',')
            sb.append('{')
            sb.append("\"id\":\"")
            appendEscapedJson(sb, entry.id)
            sb.append("\",\"content\":\"")
            appendEscapedJson(sb, entry.content)
            sb.append("\",\"scannedAtMillis\":")
            sb.append(entry.scannedAtMillis)
            sb.append('}')
        }
        sb.append(']')
        return sb.toString()
    }

    fun decode(rawJson: String?): List<QrHistoryEntry> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return try {
            val parser = JsonReader(rawJson)
            parser.parseEntries()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun prependEntry(
        existing: List<QrHistoryEntry>,
        newEntry: QrHistoryEntry,
        maxEntries: Int = MAX_HISTORY_ENTRIES
    ): List<QrHistoryEntry> {
        return (listOf(newEntry) + existing).take(maxEntries.coerceAtLeast(1))
    }

    private fun appendEscapedJson(sb: StringBuilder, value: String) {
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u%04x".format(ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
    }

    private class JsonReader(private val input: String) {
        private var pos = 0

        fun parseEntries(): List<QrHistoryEntry> {
            skipWhitespace()
            expect('[')
            skipWhitespace()
            val result = mutableListOf<QrHistoryEntry>()
            if (peek() == ']') {
                pos++
                return result
            }
            while (pos < input.length) {
                skipWhitespace()
                val entry = parseObject()
                if (entry != null) {
                    result.add(entry)
                }
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        break
                    }

                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
            return result
        }

        private fun parseObject(): QrHistoryEntry? {
            expect('{')
            skipWhitespace()
            var id: String? = null
            var content: String? = null
            var scannedAtMillis: Long? = null

            if (peek() == '}') {
                pos++
                return null
            }

            while (pos < input.length) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                skipWhitespace()
                when (key) {
                    "id" -> id = parseString()
                    "content" -> content = parseString()
                    "scannedAtMillis" -> scannedAtMillis = parseLong()
                    else -> skipValue()
                }
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        break
                    }

                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }

            val validId = id?.takeIf { it.isNotBlank() } ?: return null
            val validContent = content?.takeIf { it.isNotEmpty() } ?: return null
            val validTime = scannedAtMillis ?: return null
            return QrHistoryEntry(
                id = validId,
                content = validContent,
                scannedAtMillis = validTime
            )
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) throw IllegalArgumentException("Unterminated escape")
                        when (val escaped = input[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > input.length) throw IllegalArgumentException("Bad unicode escape")
                                val hex = input.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }

                            else -> sb.append(escaped)
                        }
                    }

                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseLong(): Long {
            val start = pos
            if (pos < input.length && input[pos] == '-') pos++
            while (pos < input.length && input[pos].isDigit()) pos++
            return input.substring(start, pos).toLong()
        }

        private fun skipValue() {
            skipWhitespace()
            when (peek()) {
                '"' -> parseString()
                '{' -> {
                    pos++
                    var depth = 1
                    while (pos < input.length && depth > 0) {
                        when (input[pos]) {
                            '"' -> parseString()
                            '{' -> {
                                depth++
                                pos++
                            }

                            '}' -> {
                                depth--
                                pos++
                            }

                            else -> pos++
                        }
                    }
                }

                '[' -> {
                    pos++
                    var depth = 1
                    while (pos < input.length && depth > 0) {
                        when (input[pos]) {
                            '"' -> parseString()
                            '[' -> {
                                depth++
                                pos++
                            }

                            ']' -> {
                                depth--
                                pos++
                            }

                            else -> pos++
                        }
                    }
                }

                else -> {
                    while (pos < input.length && input[pos] !in charArrayOf(
                            ',',
                            '}',
                            ']',
                            ' ',
                            '\t',
                            '\n',
                            '\r'
                        )
                    ) {
                        pos++
                    }
                }
            }
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) {
                pos++
            }
        }

        private fun peek(): Char? = if (pos < input.length) input[pos] else null

        private fun expect(expected: Char) {
            if (pos >= input.length || input[pos] != expected) {
                throw IllegalArgumentException("Expected '$expected' at $pos")
            }
            pos++
        }
    }

    const val MAX_HISTORY_ENTRIES = 200
}

class QrHistoryStorage(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadHistory(): List<QrHistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY, null)
        return QrHistoryCodec.decode(raw)
    }

    fun saveHistory(entries: List<QrHistoryEntry>) {
        prefs.edit {
            putString(KEY_HISTORY, QrHistoryCodec.encode(entries))
        }
    }

    fun addScan(
        content: String,
        scannedAtMillis: Long = System.currentTimeMillis()
    ): List<QrHistoryEntry> {
        val updated = QrHistoryCodec.prependEntry(
            existing = loadHistory(),
            newEntry = QrHistoryEntry(
                content = content,
                scannedAtMillis = scannedAtMillis
            )
        )
        saveHistory(updated)
        return updated
    }

    fun removeEntry(id: String): List<QrHistoryEntry> {
        val updated = loadHistory().filterNot { it.id == id }
        saveHistory(updated)
        return updated
    }

    fun clearHistory(): List<QrHistoryEntry> {
        prefs.edit { remove(KEY_HISTORY) }
        return emptyList()
    }

    companion object {
        private const val PREFS_NAME = "qr_scanner_prefs"
        private const val KEY_HISTORY = "qr_history_json"
    }
}
