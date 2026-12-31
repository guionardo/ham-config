package org.hamconfig.simplex

internal sealed interface JsonValue {
    data class Obj(val fields: Map<String, JsonValue>) : JsonValue

    data class Arr(val items: List<JsonValue>) : JsonValue

    data class Str(val value: String) : JsonValue

    data class Num(val raw: String) : JsonValue

    data class Bool(val value: Boolean) : JsonValue

    data object Null : JsonValue
}

internal class JsonParseException(message: String) : Exception(message)

internal object SimpleJson {
    fun parse(text: String): JsonValue {
        val parser = Parser(text)
        val value = parser.parseValue()
        parser.skipWhitespace()
        if (!parser.atEnd()) parser.fail("unexpected trailing content")
        return value
    }

    private class Parser(private val text: String) {
        private var index = 0
        private var depth = 0

        fun atEnd(): Boolean = index >= text.length

        fun fail(message: String): Nothing = throw JsonParseException("$message at offset $index")

        fun skipWhitespace() {
            while (index < text.length) {
                val ch = text[index]
                if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r') index++ else break
            }
        }

        fun parseValue(): JsonValue {
            skipWhitespace()
            if (index >= text.length) fail("expected value")
            if (++depth > MAX_DEPTH) fail("maximum nesting depth exceeded")
            try {
                return when (val ch = text[index]) {
                    '{' -> parseObject()
                    '[' -> parseArray()
                    '"' -> JsonValue.Str(parseString())
                    't' -> {
                        expectLiteral("true")
                        JsonValue.Bool(true)
                    }
                    'f' -> {
                        expectLiteral("false")
                        JsonValue.Bool(false)
                    }
                    'n' -> {
                        expectLiteral("null")
                        JsonValue.Null
                    }
                    '-', in '0'..'9' -> JsonValue.Num(parseNumber())
                    else -> fail("unexpected character '$ch'")
                }
            } finally {
                depth--
            }
        }

        private fun parseObject(): JsonValue.Obj {
            index++ // '{'
            skipWhitespace()
            val fields = LinkedHashMap<String, JsonValue>()
            if (index < text.length && text[index] == '}') {
                index++
                return JsonValue.Obj(fields)
            }
            while (true) {
                skipWhitespace()
                if (index >= text.length || text[index] != '"') fail("expected object key")
                val key = parseString()
                if (fields.containsKey(key)) fail("duplicate object key \"$key\"")
                skipWhitespace()
                if (index >= text.length || text[index] != ':') fail("expected ':'")
                index++
                fields[key] = parseValue()
                skipWhitespace()
                if (index >= text.length) fail("unterminated object")
                when (text[index]) {
                    ',' -> {
                        index++
                        skipWhitespace()
                    }
                    '}' -> {
                        index++
                        return JsonValue.Obj(fields)
                    }
                    else -> fail("expected ',' or '}'")
                }
            }
        }

        private fun parseArray(): JsonValue.Arr {
            index++ // '['
            skipWhitespace()
            val items = ArrayList<JsonValue>()
            if (index < text.length && text[index] == ']') {
                index++
                return JsonValue.Arr(items)
            }
            while (true) {
                items += parseValue()
                skipWhitespace()
                if (index >= text.length) fail("unterminated array")
                when (text[index]) {
                    ',' -> {
                        index++
                        skipWhitespace()
                    }
                    ']' -> {
                        index++
                        return JsonValue.Arr(items)
                    }
                    else -> fail("expected ',' or ']'")
                }
            }
        }

        private fun parseString(): String {
            if (index >= text.length || text[index] != '"') fail("expected string")
            index++
            val result = StringBuilder()
            while (index < text.length) {
                val ch = text[index++]
                when {
                    ch == '"' -> return result.toString()
                    ch == '\\' -> {
                        if (index >= text.length) fail("unterminated escape")
                        when (val escaped = text[index++]) {
                            '"' -> result.append('"')
                            '\\' -> result.append('\\')
                            '/' -> result.append('/')
                            'b' -> result.append('\b')
                            'f' -> result.append('\u000C')
                            'n' -> result.append('\n')
                            'r' -> result.append('\r')
                            't' -> result.append('\t')
                            'u' -> {
                                if (index + 4 > text.length) fail("truncated unicode escape")
                                val hex = text.substring(index, index + 4)
                                if (!hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
                                    fail("invalid unicode escape")
                                }
                                result.append(hex.toInt(16).toChar())
                                index += 4
                            }
                            else -> fail("invalid escape '\\$escaped'")
                        }
                    }
                    ch.code < 0x20 -> fail("unescaped control character in string")
                    else -> result.append(ch)
                }
            }
            fail("unterminated string")
        }

        private fun parseNumber(): String {
            val start = index
            if (text[index] == '-') {
                index++
                if (index >= text.length) fail("invalid number")
            }
            if (text[index] == '0') {
                index++
            } else if (text[index] in '1'..'9') {
                while (index < text.length && text[index] in '0'..'9') index++
            } else {
                fail("invalid number")
            }
            if (index < text.length && text[index] == '.') {
                index++
                if (index >= text.length || text[index] !in '0'..'9') fail("invalid fraction")
                while (index < text.length && text[index] in '0'..'9') index++
            }
            if (index < text.length && (text[index] == 'e' || text[index] == 'E')) {
                index++
                if (index < text.length && (text[index] == '+' || text[index] == '-')) index++
                if (index >= text.length || text[index] !in '0'..'9') fail("invalid exponent")
                while (index < text.length && text[index] in '0'..'9') index++
            }
            return text.substring(start, index)
        }

        private fun expectLiteral(literal: String) {
            if (!text.startsWith(literal, index)) fail("expected $literal")
            index += literal.length
        }
    }

    private const val MAX_DEPTH = 128
}
