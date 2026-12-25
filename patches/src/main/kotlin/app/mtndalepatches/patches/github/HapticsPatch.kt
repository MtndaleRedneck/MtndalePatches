package app.mtndalepatches.patches.github

import app.mtndalepatches.patches.common.GITHUB_HAPTICS_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch

// Compose's clickable node: the one method that runs onClick, for touch and keyboard alike.
private object ComposeClick : Fingerprint(
    definingClass = "Lx80;",
    name = "t1",
    parameters = emptyList(),
    returnType = "V",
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
