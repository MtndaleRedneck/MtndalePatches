package app.mtndalepatches.patches.github

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.mtndalepatches.patches.common.addMethod
import app.mtndalepatches.patches.common.implement
import app.mtndalepatches.patches.common.GITHUB_HOME_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.classDefByOrNull
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private object HomeRows : Fingerprint(
    // Builds the Home list; its divider ids are the only stable thing about it.
    parameters = listOf("Ljava/lang/Object;"),
    returnType = "Ljava/lang/Object;",
    strings = listOf("divider:recent", "divider:favorites"),
)

private object HomeViewCreated : Fingerprint(
    definingClass = "Lcom/github/android/home/HomeFragment;",
    parameters = listOf("Landroid/view/View;", "Landroid/os/Bundle;"),
    returnType = "V",
)

private const val HOME_FRAGMENT = "Lcom/github/android/home/HomeFragment;"

private const val HOME_LAYOUT = "Lapp/mtndalepatches/extension/github/HomeLayout;"

private val Instruction.reference get() = (this as? ReferenceInstruction)?.reference

private val installedSwitch = featureMarker(GITHUB_HOME_CONFIG)

// The name stays as released so Morphe Manager keeps the saved choice.
@Suppress("unused")
val githubHideHomeSections = patch(
    description = "Adds Home page layout: reorder and hide Home sections, and leave out empty ones.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(githubPatchSettings, installedSwitch)
    execute {
        val method = HomeRows.method
        val code = method.implementation!!.instructions.toList()
        val recent = code.withIndex().single { (_, instruction) ->
            instruction.opcode in setOf(Opcode.CONST_STRING, Opcode.CONST_STRING_JUMBO) &&
                (instruction.reference as? StringReference)?.string == "divider:recent"
        }.index
        // The list the Recent divider is added to is the finished Home list.
        val add = (recent until code.size).first {
            val called = code[it].reference as? MethodReference
            called?.definingClass == "Ljava/util/ArrayList;" && called.name == "add"
        }
        val list = (code[add] as FiveRegisterInstruction).registerC
        // It is handed to the result register right before the return.
        val handOver = (add until code.size - 1).first {
            code[it].opcode in setOf(Opcode.MOVE_OBJECT, Opcode.MOVE_OBJECT_FROM16) &&
                (code[it] as TwoRegisterInstruction).registerB == list &&
                code[it + 1].opcode == Opcode.RETURN_OBJECT
        }
        val result = (code[handOver] as TwoRegisterInstruction).registerA
        check((code[handOver + 1] as OneRegisterInstruction).registerA == result) {
            "Home sections: the app's code is not as expected ((code[handOver + 1] as OneRegisterInstruction).registerA == result)"
        }
        method.replaceInstruction(handOver,
            "invoke-static/range { v$list .. v$list }, $HOME_LAYOUT->apply(Ljava/util/List;)Ljava/util/List;")
        method.addInstructions(handOver + 1, """
            move-result-object v$list
            move-object/from16 v$result, v$list
        """.trimIndent())
        HomeViewCreated.method.addInstructions(0,
            "invoke-static/range { p0 .. p1 }, $HOME_LAYOUT->attach(Ljava/lang/Object;Landroid/view/View;)V")

        // The screens GitHub opens to choose favorites and shortcuts, known by where each one leads.
        val favorites = Fingerprint(
            definingClass = HOME_FRAGMENT,
            returnType = "V",
            parameters = emptyList(),
            filters = listOf(methodCall(definingClass = "Lcom/github/android/home/navigation/FavoritesRoute;",
                name = "<init>")),
        ).method
        val shortcuts = Fingerprint(
            definingClass = HOME_FRAGMENT,
            returnType = "V",
            parameters = emptyList(),
            filters = listOf(fieldAccess(
                definingClass = "Lcom/github/android/shortcuts/navigation/ShortcutsEntryPointRoute;",
                name = "INSTANCE")),
        ).method
        // The shortcuts screen is opened with the two calls any screen needs: find the navigator, then navigate.
        val calls = shortcuts.implementation!!.instructions.filter { it.opcode == Opcode.INVOKE_STATIC }
            .mapNotNull { it.reference as? MethodReference }
        val navigate = calls.single { it.parameterTypes.size == 4 && it.parameterTypes[3].toString() == "I" }
        val find = calls.single {
            it.parameterTypes.size == 1 && it.returnType == navigate.parameterTypes[0].toString()
        }
        // The rows are whatever the list builder makes or reuses, told apart by how each one describes itself.
        val rows = code.mapNotNull {
            when (val reference = it.reference) {
                is TypeReference -> reference.type
                is FieldReference -> reference.definingClass
                else -> null
            }
        }.distinct().mapNotNull(::classDefByOrNull)
        fun rowClass(text: String, maker: String = "toString") = rows.single { row ->
            row.methods.any { candidate ->
                candidate.name == maker && candidate.implementation?.instructions?.any {
                    (it.reference as? StringReference)?.string == text
                } == true
            }
        }.type
        // The app's own classes take the extension's interfaces.
        val layout = HOME_LAYOUT.removeSuffix(";")
        mapOf(
            rowClass("SectionDividerItem(id=") to "Divider",
            rowClass("SectionHeaderItem(titleRes=") to "Header",
            rowClass("EmptyFavorites", "<clinit>") to "Empty",
            rowClass("EmptyShortcuts", "<clinit>") to "Empty",
        ).forEach { (row, role) -> mutableClassDefBy(row).implement("$layout\$$role;") }
        val route = "Lcom/github/android/home/navigation/EditMyWorkRoute;"
        val instance = classDefByOrNull(route)!!.fields.single { it.name == "INSTANCE" }.type
        fun MethodReference.smali() = "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"
        check(navigate.parameterTypes[2].toString().startsWith("L")) {
            "Home sections: the app's code is not as expected (navigate.parameterTypes[2].toString().startsWith(\"L\"))"
        }
        mutableClassDefBy(HOME_FRAGMENT).apply {
            implement("$layout\$Screens;")
            fun opens(name: String, picker: String) = addMethod(name, emptyList(), "V", 0, """
                invoke-virtual {p0}, $HOME_FRAGMENT->$picker()V
                return-void
            """)
            opens("mtndalePickFavorites", favorites.name)
            opens("mtndalePickShortcuts", shortcuts.name)
            addMethod("mtndaleEditMyWork", emptyList(), "V", 4, """
                invoke-static {p0}, ${find.smali()}
                move-result-object v0
                sget-object v1, $route->INSTANCE:$instance
                const/4 v2, 0x0
                const/4 v3, 0x6
                invoke-static {v0, v1, v2, v3}, ${navigate.smali()}
                return-void
            """)
        }
    }
}
