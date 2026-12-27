package app.mtndalepatches.patches.github

import app.mtndalepatches.patches.common.GITHUB_HAPTICS_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode

/**
 * Compose's clickable node. Its constructor takes the interaction source, indication, two flags, the click label,
 * the role and the click itself.
 */
private object ComposeClickable : Fingerprint(
    name = "<init>",
    parameters = listOf("L", "L", "Z", "Z", "Ljava/lang/String;", "L", "L"),
)

// The one method that runs onClick, for touch and keyboard alike: it asks a composition local first, then calls
// the click.
private object ComposeClick : Fingerprint(
    classFingerprint = ComposeClickable,
    returnType = "V",
    parameters = emptyList(),
    custom = { method, _ ->
        val code = method.implementation?.instructions?.map { it.opcode }.orEmpty()
        code.firstOrNull() == Opcode.SGET_OBJECT && Opcode.CHECK_CAST in code &&
            code.count { it == Opcode.INVOKE_INTERFACE } == 2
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
