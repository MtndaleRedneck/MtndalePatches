package app.mtndalepatches.patches.swiftkey

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass

/**
 * The extension cannot name SwiftKey's scrambled classes and members, so it asks through methods that return an empty
 * string until the patch writes the name it found into them.
 */
internal fun MutableClass.fillNames(names: Map<String, String>) {
    for ((method, name) in names) {
        methods.single { it.name == method }.replaceInstruction(0, "const-string v0, \"$name\"")
    }
}
