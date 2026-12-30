package eu.kanade.tachiyomi.data.library

// KMK -->
import tachiyomi.domain.library.model.LibraryManga
import java.util.UUID

internal typealias Match = (Facts) -> Boolean?

internal class SmartRule(val name: String, val evaluate: Match, val actions: List<String>) {
    fun matches(facts: Facts) = evaluate(facts) == true
    fun matches(item: LibraryManga) = matches(Facts(item, Progress(false, null, false, null), 5))
    val id = UUID.nameUUIDFromBytes(name.toByteArray()).mostSignificantBits or Long.MIN_VALUE
}

internal object SmartRules {
    val templates = """
Reading = started AND NOT dropped AND ahead > N
Plan to read = NOT started AND NOT dropped
Dropped = dropped
Finished = started AND NOT dropped AND status = 2 AND ahead = 0
~Caught up = started AND NOT dropped AND ahead <= N AND NOT (status = 2 AND ahead = 0)
    """.trimIndent()

    fun mapped(text: String, mappings: Map<String, Int>): String {
        val lines = text.lines().map { it.substringBefore("->").trim() }.toMutableList()
        for ((name, index) in mappings) {
            require(name.none { it == '\n' || it == '\r' || it == '=' })
            val mapped = name + " =" + templates.lines()[index].substringAfter('=')
            if (mapped !in lines) lines.add(mapped)
        }
        return lines.joinToString("\n").trim()
    }

    fun categories(text: String) = saved(text.ifBlank { templates })

    private val comparison = Regex("""(read|unread|total|bookmarks|source|status|rawstatus|idle|ahead|furthest|release|refresh)\s*(>=|<=|!=|=|>|<)\s*(-?\d+(?:\.\d+)?|n)""")

    fun parse(text: String): List<SmartRule> {
        require(text.length <= 8192)
        val rules = linkedMapOf<String, SmartRule>()
        // Only earlier names may be referenced. Bound expanded work even for repeated references.
        val costs = mutableMapOf<String, Int>()
        for (line in text.lineSequence().filter { it.isNotBlank() }) {
            val name = line.substringBefore('=').trim()
            require(name.length in 1..64 && name.none { it in "=()@" } && name !in rules && rules.size < 64)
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
                            {
                                when (first(it)) {
                                    true -> true
                                    false -> right(it)
                                    null -> right(it)?.takeIf { v -> v }
                                }
                            }
                        } else {
                            {
                                when (first(it)) {
                                    false -> false
                                    true -> right(it)
                                    null -> right(it)?.takeUnless { v -> v }
                                }
                            }
                        }
                    }
                    return left
                }
                if (take("not")) {
                    val inner = expression(level)
                    return { inner(it)?.not() }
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
                    return rules.getValue(key).evaluate
                }
                cost++
                if (atom.startsWith("field.", true)) {
                    val matches = PersonalFields.predicate(atom)
                    return { matches(it.item.manga.memo) }
                }
                when (atom.lowercase()) {
                    "started" -> return { it.started }
                    "dropped" -> return { it.item.manga.dropped }
                    "library" -> return { it.item.manga.favorite }
                    "stale" -> return { it.progress.stale }
                    "unknown" -> return { it.ahead == null }
                    "always" -> return { true }
                }
                val (field, op, value) = requireNotNull(comparison.matchEntire(atom.lowercase())).destructured
                require(value != "n" || field == "ahead")
                val constant = if (value == "n") null else value.toBigDecimal()
                return predicate@{ facts ->
                    val item = facts.item
                    val target = constant ?: facts.threshold.toBigDecimal()
                    val actual = when (field) {
                        "read" -> item.readCount
                        "unread" -> item.unreadCount
                        "total" -> item.totalChapters
                        "bookmarks" -> item.bookmarkCount
                        "source" -> item.manga.source
                        "status" -> facts.status
                        "rawstatus" -> item.manga.ogStatus
                        "ahead" -> facts.ahead ?: return@predicate null
                        "furthest" -> facts.progress.furthest ?: return@predicate null
                        "release" -> days(item.latestUpload) ?: return@predicate null
                        "refresh" -> days(item.manga.lastUpdate) ?: return@predicate null
                        else -> if (item.lastRead <= 0) -1L else (System.currentTimeMillis() - item.lastRead) / 86_400_000
                    }
                    val numeric = actual.toString().toBigDecimal()
                    when (op) {
                        "=" -> numeric.compareTo(target) == 0
                        "!=" -> numeric.compareTo(target) != 0
                        ">" -> numeric > target
                        "<" -> numeric < target
                        ">=" -> numeric >= target
                        else -> numeric <= target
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

    private fun days(time: Long) = if (time > 0) (System.currentTimeMillis() - time) / 86_400_000 else null

    fun saved(text: String) = runCatching { parse(text) }.getOrDefault(emptyList())
}
// KMK <--
