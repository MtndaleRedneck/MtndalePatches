package app.mtndalepatches.patches.common

import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

// A lookup never settles for "whichever comes first". Each one says how many different members or classes its test
// fits in the supported version: one, unless it picks by position among several, where it gives that number. Any other
// number means the app's code moved, and patching stops instead of guessing.

fun matchKey(match: Any?): String = when (match) {
    is IndexedValue<*> -> matchKey(match.value)
    is ReferenceInstruction -> match.reference.toString()
    else -> match.toString()
}

fun <T> requireMatches(matches: List<T>, expected: Int): List<T> {
    val found = matches.map(::matchKey).distinct()
    check(found.size == expected) { "Expected $expected different matches, found ${found.size}: ${found.take(6)}" }
    return matches
}

inline fun <T> Iterable<T>.firstOf(expected: Int = 1, test: (T) -> Boolean): T {
    val first = first(test)
    requireMatches(filter { runCatching { test(it) }.getOrDefault(false) }, expected)
    return first
}

inline fun <T> Iterable<T>.lastOf(expected: Int = 1, test: (T) -> Boolean): T {
    val last = last(test)
    requireMatches(filter { runCatching { test(it) }.getOrDefault(false) }, expected)
    return last
}

inline fun <T> Iterable<T>.indexOfFirstOf(expected: Int = 1, test: (T) -> Boolean): Int {
    val index = indexOfFirst(test)
    // No match fails here too: a returned -1 would read on from the wrong place.
    requireMatches(filter { runCatching { test(it) }.getOrDefault(false) }, expected)
    return index
}

inline fun <T, R : Any> Iterable<T>.notNullOf(expected: Int = 1, value: (T) -> R?): R {
    val first = firstNotNullOf(value)
    requireMatches(mapNotNull { runCatching { value(it) }.getOrNull() }, expected)
    return first
}
