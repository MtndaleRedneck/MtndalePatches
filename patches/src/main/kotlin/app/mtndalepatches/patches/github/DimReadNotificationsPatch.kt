package app.mtndalepatches.patches.github

import app.mtndalepatches.patches.common.firstOf
import app.mtndalepatches.patches.common.GITHUB_DIM_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import app.morphe.patcher.literal
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

// Nothing here names a scrambled class or member: GitHub's inbox item still names itself in its toString, and the
// rest is read from the row that draws it.
private object InboxItem : Fingerprint(
    name = "toString",
    strings = listOf("NotificationItemView(title="),
)

/** Draws one inbox row from a modifier, the item, two flags and the composer. */
private object InboxRow : Fingerprint(
    returnType = "V",
    custom = { method, _ ->
        val types = method.parameterTypes.map(CharSequence::toString)
        types.size == 6 && types[1] == InboxItem.method.definingClass && types[2] == "Z" && types[3] == "Z" &&
            types[5] == "I"
    },
)

/** Compose's alpha modifier: unchanged at full strength, otherwise a graphics layer that sets only the alpha. */
private class Alpha(modifier: String) : Fingerprint(
    returnType = modifier,
    parameters = listOf(modifier, "F"),
    filters = listOf(literal(0x3f800000), literal(0x000feffb)),
)

private val installedConfig = featureMarker(GITHUB_DIM_CONFIG)

@Suppress("unused")
val githubDimReadNotifications = patch(
    description = "Fades read notifications. Turn it on in GitHub Settings, under Mtndale Patches.",
    default = false,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(githubPatchSettings, installedConfig)
    execute {
        val item = InboxItem.method.definingClass
        // toString prints the fields in order; unread is the first flag.
        val unread = InboxItem.method.implementation!!.instructions.firstOf(3) { it.opcode == Opcode.IGET_BOOLEAN }
            .let { ((it as ReferenceInstruction).reference as FieldReference).toString() }
        val row = InboxRow.method
        val rowOwner = row.definingClass
        val types = row.parameterTypes.map(CharSequence::toString)
        val modifier = types[0]
        val composer = types[4]
        val alpha = Alpha(modifier).method
        fun Instruction.callee() = (this as? ReferenceInstruction)?.reference as? MethodReference
        val instructions = row.implementation!!.instructions
        check(row.implementation!!.registerCount == 20) {
            "Dim read notifications: the app's code is not as expected (row.implementation!!.registerCount == 20)"
        }
        // The row's one padding call: a modifier and a distance in, a modifier out.
        val padding = instructions.withIndex().single { (_, instruction) ->
            val callee = instruction.callee()
            instruction.opcode == Opcode.INVOKE_STATIC && callee?.returnType == modifier &&
                callee.parameterTypes.map(CharSequence::toString) == listOf(modifier, "F")
        }.index
        val target = instructions[padding + 1] as OneRegisterInstruction
        check(target.opcode == Opcode.MOVE_RESULT_OBJECT && target.registerA == 1) {
            "Dim read notifications: the app's code is not as expected (target.opcode == Opcode.MOVE_RESULT_OBJECT && target.registerA == 1)"
        }
        val name = "mtndaleReadModifier"
        val params = listOf(modifier, item, "Z", "Z")
        val helper = ImmutableMethod(
            rowOwner, name, params.map { ImmutableMethodParameter(it, null, null) }, modifier,
            AccessFlags.PRIVATE.value or AccessFlags.STATIC.value, null, null,
            MutableMethodImplementation(5),
        ).toMutable()
        helper.addInstructions(0, "return-object p0")
        helper.addInstructionsWithLabels(0, """
            if-nez p2, :stock
            if-nez p3, :stock
            iget-boolean v0, p1, $unread
            if-nez v0, :stock
            invoke-static {}, $LOCAL_OPTIONS->dimReadNotifications()Z
            move-result v0
            if-eqz v0, :stock
            const v0, 0x3f19999a
            invoke-static {p0, v0}, $alpha
            move-result-object p0
        """.trimIndent(), ExternalLabel("stock", helper.implementation!!.instructions.first()))
        val owner = mutableClassDefBy(rowOwner)
        owner.methods.add(helper)
        // Unread titles are bold, as in Gmail. The row's text method marks an unread title with an invisible character,
        // and the title method draws a marked title in bold, so the weight travels with the text through recomposition.
        fun only(vararg parameters: String, also: (com.android.tools.smali.dexlib2.iface.Method) -> Boolean = { true }) =
            owner.methods.single { method ->
                method.parameterTypes.map(CharSequence::toString) == parameters.toList() && also(method)
            }
        val draw = only("Ljava/lang/String;", composer, "I")
        fun calls(method: com.android.tools.smali.dexlib2.iface.Method, callee: (MethodReference) -> Boolean) =
            method.implementation!!.instructions.withIndex().single { (_, instruction) ->
                instruction.callee()?.let(callee) == true
            }
        fun MethodReference.isDraw() = definingClass == rowOwner && this.name == draw.name &&
            parameterTypes.map(CharSequence::toString) == draw.parameterTypes.map(CharSequence::toString)
        // Several methods share this signature; the text method is the one that draws the title.
        val text = only(modifier, item, composer, "I") { method ->
            method.implementation!!.instructions.any { it.callee()?.isDraw() == true }
        }

        check(text.implementation!!.registerCount - 4 == 29 && draw.implementation!!.registerCount == 32) {
            "Dim read notifications: the app's code is not as expected (text.implementation!!.registerCount - 4 == 29 && draw.implementation!!.registerCount == 32)"
        }
        text.addInstructions(
            calls(text) { it.isDraw() }.index, """
                move-object/from16 v2, v30
                iget-boolean v2, v2, $unread
                invoke-static {v0, v2}, $LOCAL_OPTIONS->inboxTitle(Ljava/lang/String;Z)Ljava/lang/String;
                move-result-object v0
                const/4 v2, 0x0
            """.trimIndent(),
        )
        // The title's text style is copied here; the weight is its fourth argument, after colour and size.
        val copy = calls(draw) {
            val wanted = it.parameterTypes.map(CharSequence::toString)
            it.returnType == it.definingClass && wanted.size > 3 && wanted[0] == it.definingClass &&
                wanted[1] == "J" && wanted[2] == "J"
        }
        check((copy.value as RegisterRangeInstruction).startRegister == 13) {
            "Dim read notifications: the app's code is not as expected ((copy.value as RegisterRangeInstruction).startRegister == 13)"
        }
        val style = copy.index
        val weight = copy.value.callee()!!.parameterTypes[3].toString()
        draw.addInstructionsWithLabels(
            style, """
                invoke-static {v0}, $LOCAL_OPTIONS->boldTitle(Ljava/lang/String;)Z
                move-result v18
                if-eqz v18, :plain
                new-instance v18, $weight
                const/16 v19, 0x2bc
                invoke-direct/range {v18 .. v19}, $weight-><init>(I)V
                const/16 v19, 0x0
                const v28, 0x00fffffa
                goto :styled
                :plain
                const/16 v18, 0x0
                :styled
                nop
            """.trimIndent(),
        )
        row.addInstructions(padding + 2, """
            invoke-static {v1, p1, v3, v4}, $rowOwner->$name($modifier${item}ZZ)$modifier
            move-result-object v1
        """.trimIndent())
    }
}
