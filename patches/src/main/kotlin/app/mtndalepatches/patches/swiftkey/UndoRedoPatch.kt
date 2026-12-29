package app.mtndalepatches.patches.swiftkey

import com.android.tools.smali.dexlib2.AccessFlags
import app.mtndalepatches.patches.common.fillNames
import app.mtndalepatches.patches.common.SWIFTKEY_UNDO_REDO_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val UNDO_REDO = "$SWIFTKEY_RUNTIME/UndoRedo;"

/** Makes the toolbar button for an id. */
private object ToolbarItemFactory : Fingerprint(
    name = "invoke",
    parameters = listOf("Ljava/lang/Object;"),
    returnType = "Ljava/lang/Object;",
    strings = listOf("No toolbar item for toolbar item type "),
)

/** Builds the toolbar. Its first static list is SwiftKey's button ids. */
internal object ToolbarBuild : Fingerprint(
    parameters = listOf("Z"),
    strings = listOf("toolbar_default_order_override"),
)

/** Reads the order the user saved. */
private object SavedOrder : Fingerprint(
    parameters = emptyList(),
    returnType = "Ljava/util/List;",
    strings = listOf("seen_ordering", "item_order"),
)

/** The arrows of SwiftKey's undo icon, drawn large enough for a toolbar button. */
private val icons = resourcePatch {
    execute {
        val arrow = "M9,14L4,9l5,-5M4,9h10.5a5.5,5.5 0,0 1,0 11H11"
        val mirrored = "M15,14l5,-5l-5,-5M20,9H9.5a5.5,5.5 0,0 0,0 11H13"
        for ((name, path) in listOf("mtndale_undo" to arrow, "mtndale_redo" to mirrored)) {
            get("res/drawable/$name.xml").apply { parentFile.mkdirs() }.writeText(
                """<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp"
    android:viewportWidth="24" android:viewportHeight="24">
    <path android:pathData="$path" android:strokeColor="#FFFFFFFF" android:strokeWidth="2"
        android:strokeLineCap="round" android:strokeLineJoin="round"/>
</vector>
""",
            )
        }
    }
}

private val undoRedoMarker = featureMarker(SWIFTKEY_UNDO_REDO_CONFIG)

val swiftKeyUndoRedo = patch(
    description = "Adds undo and redo buttons to the toolbar.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(swiftKeyPatchSettings, undoRedoMarker, swiftKeyToolbarItems, icons)
    extendWith("extensions/swiftkey.mpe")

    execute {
        // The buttons act on the keyboard's text field, so they need the keyboard itself.
        Fingerprint(
            definingClass = "Lcom/touchtype/KeyboardService;",
            name = "onStartInputView",
            parameters = listOf("Landroid/view/inputmethod/EditorInfo;", "Z"),
            returnType = "V",
        ).method.addInstructions(
            0,
            "invoke-static/range {p0 .. p0}, $UNDO_REDO->keyboardStarted(Landroid/inputmethodservice/InputMethodService;)V",
        )

        val ids = ToolbarBuild.method.implementation!!.instructions
            .filter { it.opcode == Opcode.SGET_OBJECT }
            .map { (it as ReferenceInstruction).reference as FieldReference }
            .filter { it.type == "Ljava/util/List;" }
            .distinctBy { it.toString() }
            .single()
        val setup = mutableClassDefBy(ids.definingClass).methods.single { it.name == "<clinit>" }
        val store = setup.implementation!!.instructions.withIndex().single { (_, instruction) ->
            instruction.opcode == Opcode.SPUT_OBJECT &&
                (instruction as ReferenceInstruction).reference.toString() == ids.toString()
        }
        val list = (store.value as OneRegisterInstruction).registerA
        setup.addInstructions(
            store.index,
            """
                invoke-static/range {v$list .. v$list}, $UNDO_REDO->ids(Ljava/util/List;)Ljava/util/List;
                move-result-object v$list
            """.trimIndent(),
        )

        val factory = ToolbarItemFactory.method
        // The interface every toolbar button implements, found on the buttons this method makes.
        val button = factory.implementation!!.instructions
            .filter { it.opcode == Opcode.NEW_INSTANCE }
            .mapNotNull { classDefByOrNull(((it as ReferenceInstruction).reference as TypeReference).type) }
            .flatMap { it.interfaces }
            .distinct()
            .single { name -> classDefByOrNull(name)?.methods?.any { it.name == "getItemId" } == true }
        // A press is the interface's one abstract method that takes the press listener and returns nothing. The
        // extension is told its name, so no other method a build may add counts as a press.
        val presses = classDefByOrNull(button)!!.methods.filter {
            AccessFlags.ABSTRACT.isSet(it.accessFlags) && it.returnType == "V" &&
                it.parameterTypes.singleOrNull()?.startsWith("L") == true
        }
        check(presses.size == 1) { "Undo and redo: expected one press method on $button, found ${presses.map { it.name }}" }
        mutableClassDefBy(UNDO_REDO).fillNames(mapOf("pressName" to presses.single().name))

        factory.addInstructionsWithLabels(
            0,
            """
                move-object/from16 v0, p1
                const-class v1, $button
                invoke-static {v0, v1}, $UNDO_REDO->item(Ljava/lang/Object;Ljava/lang/Class;)Ljava/lang/Object;
                move-result-object v0
                if-eqz v0, :stock
                return-object v0
            """.trimIndent(),
            ExternalLabel("stock", factory.getInstruction(0)),
        )

        val saved = SavedOrder.method
        saved.implementation!!.instructions.withIndex()
            .filter { (_, instruction) -> instruction.opcode == Opcode.RETURN_OBJECT }
            .map { it.index to (it.value as OneRegisterInstruction).registerA }
            .asReversed()
            .forEach { (index, register) ->
                saved.addInstructions(
                    index,
                    """
                        invoke-static/range {v$register .. v$register}, $UNDO_REDO->order(Ljava/util/List;)Ljava/util/List;
                        move-result-object v$register
                    """.trimIndent(),
                )
            }
    }
}
