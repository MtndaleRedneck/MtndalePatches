package app.mtndalepatches.patches.github

import app.mtndalepatches.patches.common.GITHUB_HAPTICS_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method

/**
 * Compose's clickable node, known by its constructor: the interaction source, indication, two flags, the click label,
 * the role and the click itself.
 */
private fun Method.buildsClickable() = name == "<init>" && parameterTypes.map(CharSequence::toString).let {
    it.size == 7 && it[2] == "Z" && it[3] == "Z" && it[4] == "Ljava/lang/String;" &&
        listOf(it[0], it[1], it[5], it[6]).all { type -> type.startsWith("L") }
}

// The one method that runs onClick, for touch and keyboard alike: it asks a composition local first, then calls
// the click. Other classes have a constructor of the same shape, so both are asked of one class at once.
private object ComposeClick : Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    custom = { method, classDef ->
        val code = method.implementation?.instructions?.map { it.opcode }.orEmpty()
        code.firstOrNull() == Opcode.SGET_OBJECT && Opcode.CHECK_CAST in code &&
            code.count { it == Opcode.INVOKE_INTERFACE } == 2 && classDef.methods.any { it.buildsClickable() }
    },
)

private val hapticsMarker = featureMarker(GITHUB_HAPTICS_CONFIG)

val githubHaptics = patch(default = true) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(githubPatchSettings, hapticsMarker)
    execute {
        ComposeClick.method.addInstructions(0,
            "invoke-static {}, Lapp/mtndalepatches/extension/github/Haptics;->composeTap()V")
    }
}
