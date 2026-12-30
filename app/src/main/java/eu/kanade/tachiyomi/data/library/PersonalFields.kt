package eu.kanade.tachiyomi.data.library

// KMK -->
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal object PersonalFields {
    const val KEY = "somyo.fields"
    private val name = Regex("""[\p{L}\d_-]{1,32}""")
    private val test = Regex("""field\.([\p{L}\d_-]{1,32})\s*(>=|<=|!=|=|>|<)\s*(.+)""", RegexOption.IGNORE_CASE)

    fun parse(text: String): JsonObject {
        val fields = linkedMapOf<String, JsonPrimitive>()
        for (line in text.lineSequence().filter { it.isNotBlank() }) {
            val key = line.substringBefore('=').trim().lowercase()
            val value = line.substringAfter('=', "").trim()
            require(name.matches(key) && key !in fields && fields.size < 32 && value.length in 1..128)
            fields[key] = JsonPrimitive(value)
        }
        return JsonObject(fields)
    }

    fun predicate(atom: String): (JsonObject) -> Boolean {
        val (key, op, value) = requireNotNull(test.matchEntire(atom)).destructured
        val target = if (op == "=" || op == "!=") null else value.toBigDecimal()
        return match@{ memo ->
            val fields = memo[KEY] as? JsonObject ?: return@match false
            val actual = (fields[key.lowercase()] as? JsonPrimitive)?.content ?: return@match false
            if (target == null) return@match actual.equals(value, true) == (op == "=")
            val number = actual.toBigDecimalOrNull() ?: return@match false
            when (op) {
                ">" -> number > target
                "<" -> number < target
                ">=" -> number >= target
                else -> number <= target
            }
        }
    }
}
// KMK <--
