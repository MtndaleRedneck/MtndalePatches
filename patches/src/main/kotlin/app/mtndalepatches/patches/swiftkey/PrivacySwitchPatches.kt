/*
 * The hook points follow the SwiftKey toolbar and telemetry patches of MadKarma and arandomhooman; the code here is
 * our own.
 */
package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.indexOfFirstOf
import app.mtndalepatches.patches.common.SWIFTKEY_PASSWORD_CONFIG
import app.mtndalepatches.patches.common.SWIFTKEY_TELEMETRY_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.mtndalepatches.patches.common.addMethod
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resourceLiteral
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val SWITCHES = "$SWIFTKEY_RUNTIME/Switches;"

/** The toolbar model's only method that knows about first time device setup. */
private object ToolbarModel : Fingerprint(returnType = "V", parameters = emptyList(), strings = listOf("device_provisioned"))

/**
 * The toolbar model's method that shows or hides the toolbar: it combines three of the model's flags, the middle one
 * negated, which is the flag set where predictions are off.
 */
private object ToolbarVisibility : Fingerprint(
    classFingerprint = ToolbarModel,
    returnType = "V",
    parameters = emptyList(),
    custom = { method, classDef ->
        method.implementation?.instructions?.count {
            it.opcode == Opcode.IGET_BOOLEAN &&
                ((it as ReferenceInstruction).reference as FieldReference).definingClass == classDef.type
        } == 3
    },
)

/** Every usage event goes through here into the upload queue. */
private object TelemetryQueue : Fingerprint(
    parameters = listOf("Lorg/apache/avro/generic/GenericRecord;"),
    returnType = "V",
    // Older builds write the record without first staging it, so "staging" is not in every release.
    strings = listOf("writing"),
)

private object AdjustStart : Fingerprint(
    returnType = "V",
    parameters = listOf("Z"),
    filters = listOf(methodCall(definingClass = "Lcom/adjust/sdk/Adjust;", name = "initSdk")),
)

/** The clipboard suggestion's Translate action, known by its icon. */
private object TranslateClipAction : Fingerprint(
    returnType = "I",
    parameters = emptyList(),
    filters = listOf(resourceLiteral(ResourceType.DRAWABLE, "ic_translator")),
)

/** Says whether an action of the clipboard suggestion is offered. */
private object ClipActionOffered : Fingerprint(
    returnType = "Z",
    parameters = listOf("L"),
    strings = listOf("EntitySmartClipActions are not feature actions"),
)

/** The clipboard suggestion's button that opens a copied address in Bing Maps. */
private object MapsClipAction : Fingerprint(name = "toString", strings = listOf("EntitySmartClipExternalAction(clipEntity="))

/** The clipboard suggestion that pastes one thing found in the copied text, such as an address or an email. */
private object FoundClipAction : Fingerprint(name = "toString", strings = listOf("EntitySmartClipInsertionAction(clipEntity="))

private val passwordMarker = featureMarker(SWIFTKEY_PASSWORD_CONFIG)
private val telemetryMarker = featureMarker(SWIFTKEY_TELEMETRY_CONFIG)

@Suppress("unused")
val swiftKeyPasswordToolbar = patch(
    description = "Adds a switch that shows the toolbar and clipboard in password fields.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(swiftKeyPatchSettings, passwordMarker)
    extendWith("extensions/swiftkey.mpe")

    execute {
        val method = ToolbarVisibility.method
        check(method.implementation!!.registerCount in 2..16) {
            "Privacy switch: the app's code is not as expected (method.implementation!!.registerCount in 2..16)"
        }
        val code = method.implementation!!.instructions.toList()
        // The flag read right before the one test for "not zero".
        val suppressed = (code[code.indexOfFirstOf { it.opcode == Opcode.IF_NEZ } - 1] as ReferenceInstruction)
            .reference as FieldReference
        check(suppressed.definingClass == method.definingClass && suppressed.type == "Z") {
            "Privacy switch: the app's code is not as expected (suppressed.definingClass == method.definingClass && suppressed.type == \"Z\")"
        }
        method.addInstructionsWithLabels(
            0,
            """
                invoke-static {}, $SWITCHES->toolbarInPasswordFields()Z
                move-result v0
                if-eqz v0, :stock
                const/4 v0, 0x0
                iput-boolean v0, p0, $suppressed
            """,
            ExternalLabel("stock", method.getInstruction(0)),
        )
    }
}

@Suppress("unused")
val swiftKeyHideTranslateChip = patch(
    description = "Hides the Translate button that shows next to the paste suggestion.",
    default = true,
) {
    compatibleWith(SWIFTKEY)

    execute {
        val translate = TranslateClipAction.originalClassDef.type
        val offered = ClipActionOffered.method
        // The method names each action it asks about, so the one found by its icon must be among them.
        check(offered.implementation!!.instructions.any {
            it.opcode == Opcode.SGET_OBJECT &&
                ((it as ReferenceInstruction).reference as FieldReference).definingClass == translate
        })
        check(offered.implementation!!.registerCount - 2 in 1..14) {
            "Privacy switch: the app's code is not as expected (offered.implementation!!.registerCount - 2 in 1..14)"
        }
        offered.addInstructionsWithLabels(
            0,
            """
                instance-of v0, p1, $translate
                if-eqz v0, :stock
                const/4 v0, 0x0
                return v0
            """,
            ExternalLabel("stock", offered.getInstruction(0)),
        )
    }
}

@Suppress("unused")
val swiftKeyHideMapChips = patch(
    description = "Hides the map suggestions that show next to the paste suggestion.",
    default = true,
) {
    compatibleWith(SWIFTKEY)

    execute {
        val maps = MapsClipAction.originalClassDef.type
        val found = FoundClipAction.originalClassDef
        // Both suggestions keep what was found in one field, and what kind of thing it is in an enum.
        val entity = found.fields.single { !AccessFlags.STATIC.isSet(it.accessFlags) }
        val kind = classDefBy(entity.type).fields.single { field ->
            !AccessFlags.STATIC.isSet(field.accessFlags) && classDefByOrNull(field.type)?.superclass == "Ljava/lang/Enum;"
        }
        check(classDefBy(kind.type).methods.single { it.name == "<clinit>" }.implementation!!.instructions.any {
            ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "ADDRESS"
        }) { "Map suggestions: the app no longer marks addresses" }

        // The list of suggestions is built beside the method that says which actions are offered.
        val owner = mutableClassDefBy(ClipActionOffered.method.definingClass)
        val build = owner.methods.single { method ->
            method.returnType == "Ljava/util/ArrayList;" && method.implementation?.instructions?.any {
                it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == maps
            } == true
        }
        val code = build.implementation!!
        val self = code.registerCount - 1 - build.parameterTypes.size
        check(self < 16 && code.instructions.none {
            it.opcode.setsRegister() && (it as OneRegisterInstruction).registerA == self
        }) { "Map suggestions: the list builder no longer keeps its own object" }

        owner.addMethod(
            "patch_dropMapSuggestions", listOf("Ljava/util/ArrayList;"), "V", locals = 3,
            body = """
                invoke-virtual {p1}, Ljava/util/ArrayList;->iterator()Ljava/util/Iterator;
                move-result-object v0
                :next
                invoke-interface {v0}, Ljava/util/Iterator;->hasNext()Z
                move-result v1
                if-eqz v1, :done
                invoke-interface {v0}, Ljava/util/Iterator;->next()Ljava/lang/Object;
                move-result-object v1
                instance-of v2, v1, $maps
                if-nez v2, :drop
                instance-of v2, v1, ${found.type}
                if-eqz v2, :next
                check-cast v1, ${found.type}
                iget-object v1, v1, $entity
                iget-object v1, v1, $kind
                invoke-virtual {v1}, Ljava/lang/Enum;->name()Ljava/lang/String;
                move-result-object v1
                const-string v2, "ADDRESS"
                invoke-virtual {v2, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
                move-result v1
                if-eqz v1, :next
                :drop
                invoke-interface {v0}, Ljava/util/Iterator;->remove()V
                goto :next
                :done
                return-void
            """,
        )
        // Filtered on the way out, so what SwiftKey decides from the full list stays as it was.
        val returns = code.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_OBJECT }
        check(returns.isNotEmpty()) { "Map suggestions: the list builder no longer returns its list" }
        for ((index, instruction) in returns.asReversed()) {
            val list = (instruction as OneRegisterInstruction).registerA
            check(list < 16) { "Map suggestions: the list is out of reach" }
            build.addInstructions(
                index,
                "invoke-virtual {v$self, v$list}, ${owner.type}->patch_dropMapSuggestions(Ljava/util/ArrayList;)V",
            )
        }
    }
}

@Suppress("unused")
val swiftKeyTelemetrySwitch = patch(
    description = "Adds a switch that stops SwiftKey's usage records and Adjust tracking.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(swiftKeyPatchSettings, telemetryMarker)
    extendWith("extensions/swiftkey.mpe")

    execute {
        val queue = TelemetryQueue.method
        check(queue.implementation!!.registerCount > 2) {
            "Privacy switch: the app's code is not as expected (queue.implementation!!.registerCount > 2)"
        }
        queue.addInstructionsWithLabels(
            0,
            """
                invoke-static {}, $SWITCHES->telemetryOff()Z
                move-result v0
                if-eqz v0, :stock
                return-void
            """,
            ExternalLabel("stock", queue.getInstruction(0)),
        )
        val start = AdjustStart.method
        val (index, call) = start.implementation!!.instructions.withIndex().single { (_, instruction) ->
            (instruction as? ReferenceInstruction)?.reference.toString() ==
                "Lcom/adjust/sdk/Adjust;->initSdk(Lcom/adjust/sdk/AdjustConfig;)V"
        }
        val register = (call as Instruction35c).registerC
        start.replaceInstruction(index, "invoke-static {v$register}, $SWITCHES->startAdjust(Ljava/lang/Object;)V")
    }
}

@Suppress("unused")
val swiftKeyHideCopyPopups = patch(
    name = "Hide copy popups",
    description = "Keeps copied text on the suggestion bar and hides the extra cards next to it, such as search, " +
        "translate, maps, and things found in the text.",
    default = true,
) {
    compatibleWith(SWIFTKEY)

    execute {
        // Every extra card comes from one list, built beside the method that says which are offered. The copied
        // text is a separate view, so an empty list leaves it alone on the bar.
        val maps = MapsClipAction.originalClassDef.type
        val build = mutableClassDefBy(ClipActionOffered.method.definingClass).methods.single { method ->
            method.returnType == "Ljava/util/ArrayList;" && method.implementation?.instructions?.any {
                it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == maps
            } == true
        }
        check(build.implementation!!.registerCount > build.parameterTypes.size + 1) {
            "Copy popups: the app's code is not as expected (no register free in the card list)"
        }
        build.addInstructions(
            0,
            """
                new-instance v0, Ljava/util/ArrayList;
                invoke-direct {v0}, Ljava/util/ArrayList;-><init>()V
                return-object v0
            """,
        )
    }
}
