package ua.outage.volyn.data.remote

/**
 * Normalizes the "Будинок" cell of the official tables into a set of comparable
 * house numbers: "24, 24а, 28 А, 17-19, 20 б" -> {24, 24A, 28A, 17, 18, 19, 20Б}.
 */
object HouseNormalizer {

    private val HOMOGLYPHS = mapOf(
        'а' to 'A', 'е' to 'E', 'о' to 'O', 'р' to 'P',
        'с' to 'C', 'х' to 'X', 'у' to 'Y', 'і' to 'I',
    )
    private val RANGE = Regex("""^(\d+)\s*[-–—]\s*(\d+)$""")

    fun normalize(raw: String): Set<String> = raw
        .split(',', ';')
        .flatMap { expand(it.trim()) }
        .filter { it.isNotEmpty() }
        .toSet()

    private fun expand(part: String): Set<String> {
        if (part.isEmpty()) return emptySet()
        RANGE.matchEntire(part)?.let { match ->
            val from = match.groupValues[1].toIntOrNull() ?: return emptySet()
            val to = match.groupValues[2].toIntOrNull() ?: return emptySet()
            if (to < from || to - from > 200) return emptySet()
            return (from..to).map { it.toString() }.toSet()
        }
        val canonical = buildString {
            part.uppercase().forEach { ch ->
                append(HOMOGLYPHS[ch.lowercaseChar()] ?: ch)
            }
        }.replace(Regex("""[\s/]"""), "")
        return setOf(canonical)
    }
}
