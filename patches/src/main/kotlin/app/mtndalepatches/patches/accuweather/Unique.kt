package app.mtndalepatches.patches.accuweather

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.Match
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod

/** The only match of a hook. Stops the patch when a newer app has none, or more than one. */
context(_: BytecodePatchContext)
internal fun Fingerprint.only(what: String): Match {
    val matches = matchAllOrNull().orEmpty()
    if (matches.size != 1) throw PatchException("Expected one $what, found ${matches.size}")
    return matches.single()
}

/** Fails the patch unless v0 to v[count - 1] are locals, so injected code cannot overwrite a parameter. */
internal fun MutableMethod.requireLocals(count: Int) {
    val parameters = parameterTypes.sumOf { if (it.toString() == "J" || it.toString() == "D") 2 else 1.toInt() } +
        if (com.android.tools.smali.dexlib2.AccessFlags.STATIC.isSet(accessFlags)) 0 else 1
    if (implementation!!.registerCount - parameters < count) throw PatchException("Not enough registers in $name")
}
