package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.addMethod
import app.mtndalepatches.patches.common.firstOf
import app.mtndalepatches.patches.common.implement
import app.mtndalepatches.patches.common.indexOfFirstOf
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.classDefBy
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val RUNTIME = "Lapp/mtndalepatches/extension/swiftkey/ThemeColor"

/** The suggestion bar's button for more results, which colours its icon from the theme. */
private object ExpandButtonTheme : Fingerprint(
    definingClass = "Lcom/touchtype/keyboard/expandedcandidate/ExpandedResultsOverlayOpenButton;",
    name = "onThemeChanged",
)

private val Instruction.field get() = (this as? ReferenceInstruction)?.reference as? FieldReference
private val Instruction.method get() = (this as? ReferenceInstruction)?.reference as? MethodReference

/**
 * Gives our buttons the icon colour of SwiftKey's theme. The clipboard button and the emoji lock both depend on it, so
 * the lock is themed when the clipboard shortcuts are left out.
 */
internal val swiftKeyThemeColor = bytecodePatch {
    extendWith("extensions/swiftkey.mpe")

    execute {
        // Theme source, current theme, then three steps down to the colour itself.
        val themed = ExpandButtonTheme.method.implementation!!.instructions.toList()
        val value = themed.indexOfFirstOf { it.method?.returnType == "Ljava/lang/Integer;" }
        val (styles, barStyle, iconColor) = themed.take(value).mapNotNull { it.field }.takeLast(3)
        check(barStyle.definingClass == styles.type && iconColor.definingClass == barStyle.type &&
            themed[value].method!!.definingClass == iconColor.type)
        val themeSource = themed.firstOf(5) { it.field != null }.field!!.type
        val currentTheme = classDefBy(themeSource).methods.single {
            it.returnType == styles.definingClass && it.parameterTypes.isEmpty()
        }
        val container = StockCandidateContainer.method
        val bar = classDefBy(container.definingClass)

        // The extension calls SwiftKey through its own interface, from another class.
        fun public(flags: Int, what: String) = check(AccessFlags.PUBLIC.isSet(flags)) { "$what is not public" }
        fun public(type: String) = classDefBy(type).also { public(it.accessFlags, type) }
        fun ref(owner: String, name: String): String {
            val field = public(owner).fields.single { it.name == name }
            public(field.accessFlags, "$owner->$name")
            return "$owner->$name:${field.type}"
        }
        fun call(owner: String, name: String): String {
            val method = public(owner).methods.single { it.name == name && it.parameterTypes.isEmpty() }
            public(method.accessFlags, "$owner->$name")
            val kind = if (AccessFlags.INTERFACE.isSet(public(owner).accessFlags)) "invoke-interface" else "invoke-virtual"
            return "$kind {v0}, $owner->$name()${method.returnType}"
        }

        val source = bar.fields.single { it.type == themeSource }.name
        val theme = currentTheme.returnType

        mutableClassDefBy("$RUNTIME\$Calls;").apply {
            implement("$RUNTIME\$Bar;")
            addMethod("mtndaleThemeColor", listOf("Landroid/view/View;"), "I", 1, """
                check-cast p1, ${bar.type}
                iget-object v0, p1, ${ref(bar.type, source)}
                ${call(themeSource, currentTheme.name)}
                move-result-object v0
                check-cast v0, $theme
                iget-object v0, v0, ${ref(theme, styles.name)}
                iget-object v0, v0, ${ref(barStyle.definingClass, barStyle.name)}
                iget-object v0, v0, ${ref(iconColor.definingClass, iconColor.name)}
                ${call(iconColor.type, themed[value].method!!.name)}
                move-result-object v0
                invoke-virtual {v0}, Ljava/lang/Integer;->intValue()I
                move-result v0
                return v0
            """)
        }

        val returns = container.implementation!!.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }
        check(returns.isNotEmpty()) {
            "Theme color: the app's code is not as expected (returns.isNotEmpty())"
        }
        for ((index, _) in returns.asReversed()) {
            container.addInstructions(index, "invoke-static/range {p0 .. p0}, $RUNTIME;->barBuilt(Landroid/view/View;)V")
        }
    }
}
