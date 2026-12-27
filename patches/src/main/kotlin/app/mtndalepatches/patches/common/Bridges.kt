package app.mtndalepatches.patches.common

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

/**
 * Makes a class of the app, or of the extension, implement an interface, so that the other side calls it directly
 * instead of looking scrambled names up while the app runs.
 */
internal fun MutableClass.implement(type: String) {
    interfaces.add(type)
}

/**
 * Adds a public method. [locals] is the number of v registers the body uses; p0 is the object itself and the
 * parameters follow. Only types that take one register are supported.
 */
internal fun MutableClass.addMethod(name: String, parameters: List<String>, returns: String, locals: Int, body: String) {
    check(methods.none { it.name == name && it.parameterTypes.map(CharSequence::toString) == parameters }) {
        "$type already has $name"
    }
    val method = ImmutableMethod(
        type, name, parameters.map { ImmutableMethodParameter(it, null, null) }, returns,
        AccessFlags.PUBLIC.value, null, null, MutableMethodImplementation(locals + 1 + parameters.size),
    ).toMutable()
    method.addInstructions(0, body.trimIndent())
    methods.add(method)
}
