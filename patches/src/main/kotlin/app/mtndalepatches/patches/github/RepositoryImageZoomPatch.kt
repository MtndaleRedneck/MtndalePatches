package app.mtndalepatches.patches.github

import app.mtndalepatches.patches.common.GITHUB_ZOOM_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction21c
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val ORIGINAL_VIEW = "Landroid/widget/ImageView;"
private const val ZOOM_VIEW = "Lapp/mtndalepatches/extension/github/RepositoryZoomView;"
private object RepositoryImage : Fingerprint(
    definingClass = "Lcom/github/android/repository/file/RepositoryFileFragment;",
    // The fragment's one method that makes an image view from one of GitHub's objects.
    parameters = listOf("L"),
    returnType = ORIGINAL_VIEW,
)

private val installedSwitch = featureMarker(GITHUB_ZOOM_CONFIG)

@Suppress("unused")
val githubRepositoryImageZoom = patch(
    description = "Adds a switch for pinch and double tap zoom on images in repository files.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(githubPatchSettings, installedSwitch)
    extendWith("extensions/github.mpe")
    execute {
        val method = RepositoryImage.method
        val instructions = method.implementation!!.instructions
        val view = instructions.withIndex().single { (_, candidate) ->
            candidate.opcode == Opcode.NEW_INSTANCE &&
                ((candidate as ReferenceInstruction).reference as? TypeReference)?.type == ORIGINAL_VIEW
        }
        val constructor = instructions.withIndex().single { (_, candidate) ->
            val callee = (candidate as? ReferenceInstruction)?.reference as? MethodReference
            candidate.opcode == Opcode.INVOKE_DIRECT && callee?.definingClass == ORIGINAL_VIEW &&
                callee.name == "<init>" && callee.parameterTypes.map { it.toString() } == listOf("Landroid/content/Context;")
        }
        val target = (view.value as Instruction21c).registerA
        val invoke = constructor.value as Instruction35c
        check(view.index < constructor.index && invoke.registerC == target && invoke.registerCount == 2) {
            "Repository image zoom: the image view is not built from a context as expected"
        }
        method.replaceInstruction(constructor.index,
            "invoke-direct {v$target, v${invoke.registerD}}, $ZOOM_VIEW-><init>(Landroid/content/Context;)V")
        method.replaceInstruction(view.index, "new-instance v$target, $ZOOM_VIEW")
    }
}
