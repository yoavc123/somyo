package eu.kanade.tachiyomi.data.library

// KMK -->
import tachiyomi.domain.library.model.LibraryManga
import java.util.UUID

internal typealias Match = (LibraryManga) -> Boolean

internal class SmartRule(val name: String, val matches: Match, val actions: List<String>) {
    val id = UUID.nameUUIDFromBytes(name.toByteArray()).mostSignificantBits or Long.MIN_VALUE
}

internal object SmartRules {
    private val comparison = Regex("""(read|unread|total|bookmarks|source|status|idle)\s*(>=|<=|!=|=|>|<)\s*(-?\d+)""")

    fun parse(text: String): List<SmartRule> {
        require(text.length <= 8192)
        val rules = linkedMapOf<String, SmartRule>()
        // Only earlier names may be referenced. Bound expanded work even for repeated references.
        val costs = mutableMapOf<String, Int>()
        for (line in text.lineSequence().filter { it.isNotBlank() }) {
            val name = line.substringBefore('=').trim()
            require(name.matches(Regex("""[\p{L}\d_-]{1,32}""")) && name !in rules && rules.size < 64)
            val actions = if ("->" in line) {
                line.substringAfter("->").split(',').map { it.trim() }.distinct().onEach { action ->
                    require(
                        when (action.substringBefore(' ')) {
                            "notify" -> action == "notify"
                            "category" -> action.substringAfter(' ', "").isNotBlank()
                            "interval" -> action.substringAfter(' ').toIntOrNull() in 1..90
                            "download" -> action.substringAfter(' ').toIntOrNull() in 1..10
                            else -> false
                        },
                    )
                }
            } else {
                emptyList()
            }
            val tokens = line.substringBefore("->").substringAfter('=', "").replace("(", " ( ").replace(")", " ) ")
                .trim().split(Regex("""\s+"""))
            require(tokens.size in 1..128)
            var index = 0
            var cost = 0
            fun take(word: String) = if (tokens.getOrNull(index).equals(word, true)) {
                index++
                true
            } else {
                false
            }

            fun expression(level: Int): Match {
                if (level < 2) {
                    var left = expression(level + 1)
                    while (take(if (level == 0) "or" else "and")) {
                        val first = left
                        val right = expression(level + 1)
                        left = if (level == 0) {
                            { first(it) || right(it) }
                        } else {
                            { first(it) && right(it) }
                        }
                    }
                    return left
                }
                if (take("not")) {
                    val inner = expression(level)
                    return { !inner(it) }
                }
                if (take("(")) {
                    val inner = expression(0)
                    require(take(")"))
                    return inner
                }
                val start = index
                while (index < tokens.size && tokens[index].lowercase() !in listOf("and", "or", ")")) index++
                val atom = tokens.subList(start, index).joinToString(" ")
                if (atom.startsWith("@")) {
                    val key = atom.drop(1)
                    cost += requireNotNull(costs[key])
                    return rules.getValue(key).matches
                }
                cost++
                if (atom.startsWith("field.", true)) {
                    val matches = PersonalFields.predicate(atom)
                    return { matches(it.manga.memo) }
                }
                val (field, op, value) = requireNotNull(comparison.matchEntire(atom.lowercase())).destructured
                val target = value.toLong()
                return { item ->
                    val actual = when (field) {
                        "read" -> item.readCount
                        "unread" -> item.unreadCount
                        "total" -> item.totalChapters
                        "bookmarks" -> item.bookmarkCount
                        "source" -> item.manga.source
                        "status" -> item.manga.status
                        else -> if (item.lastRead <= 0) -1L else (System.currentTimeMillis() - item.lastRead) / 86_400_000
                    }
                    when (op) {
                        "=" -> actual == target
                        "!=" -> actual != target
                        ">" -> actual > target
                        "<" -> actual < target
                        ">=" -> actual >= target
                        else -> actual <= target
                    }
                }
            }
            val predicate = expression(0)
            require(index == tokens.size && cost <= 256)
            costs[name] = cost
            rules[name] = SmartRule(name, predicate, actions)
        }
        return rules.values.toList()
    }

    fun saved(text: String) = runCatching { parse(text) }.getOrDefault(emptyList())
}
// KMK <--
