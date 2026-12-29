package app.mtndalepatches.patches.accuweather

import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resourceLiteral
import app.morphe.patcher.util.addMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private val LABEL_ARGUMENTS = listOf("I", "Ljava/util/List;")
private val DIRECT_CALLS = setOf(Opcode.INVOKE_DIRECT, Opcode.INVOKE_DIRECT_RANGE)
private val OBJECT_MOVES = setOf(Opcode.MOVE_OBJECT, Opcode.MOVE_OBJECT_FROM16, Opcode.MOVE_OBJECT_16)

private fun Instruction.registers(): List<Int> = when (this) {
    is RegisterRangeInstruction -> List(registerCount) { startRegister + it }
    is FiveRegisterInstruction -> listOf(registerC, registerD, registerE, registerF, registerG).take(registerCount)
    else -> emptyList()
}

/** The one field the class's only matching constructor stores its argument register [argument] in (p0 is 0). */
private fun ClassDef.fieldStoredFrom(argument: Int, signature: (List<String>) -> Boolean): FieldReference {
    val constructor = methods.singleOrNull { it.name == "<init>" && signature(it.parameterTypes.map(CharSequence::toString)) }
        ?: throw PatchException("Expected one constructor in $type")
    val body = constructor.implementation!!
    val wide = constructor.parameterTypes.count { it.toString() == "J" || it.toString() == "D" }
    val register = body.registerCount - (1 + constructor.parameterTypes.size + wide) + argument
    return body.instructions.filter {
        it.opcode.name.startsWith("iput") && (it as TwoRegisterInstruction).registerA == register
    }.map { (it as ReferenceInstruction).reference as FieldReference }.singleOrNull()
        ?: throw PatchException("Expected one field stored from argument $argument in $type")
}

/** The rows that can be hidden: the app's name for each one's label, and the key of its switch. */
private val ROWS = listOf(
    "indoor_humidity" to "hide_indoor_humidity",
    "visibility" to "hide_visibility",
    "ceiling" to "hide_cloud_ceiling",
    "air_quality" to "hide_air_quality",
)

/** Builds the built-in Today screen's model, including its list of current condition rows. */
private object TodayModel : Fingerprint(
    filters = ROWS.map { (label, _) -> resourceLiteral(ResourceType.STRING, label) },
)

private val detailrowsMarker = featureMarker("app.mtndalepatches.enabled.accuweather.detailrows")

@Suppress("unused")
val accuWeatherDetailRows = bytecodePatch(
    name = "Fewer detail rows",
    description = "Removes Indoor Humidity, Air Quality, Visibility, and Cloud Ceiling from the built-in Today screen.",
    default = true,
) {
    compatibleWith(ACCUWEATHER)
    dependsOn(accuWeatherRuntime, accuWeatherPatchSettings, detailrowsMarker)

    execute {
        val match = TodayModel.only("Today screen model")
        val labels = match.instructionMatches.map { (it.instruction as WideLiteralInstruction).wideLiteral.toInt() }
        val method = match.method
        val code = method.implementation!!.instructions.toList()

        // The rows are gathered with filled-new-array, turned into a list, and passed on.
        val arrays = code.indices.filter { code[it].opcode == Opcode.FILLED_NEW_ARRAY_RANGE }
        if (arrays.size != 1) throw PatchException("Expected one row array, found ${arrays.size}")
        val array = arrays.single()
        val result = array + 3
        if (result >= code.size || code[result].opcode != Opcode.MOVE_RESULT_OBJECT ||
            ((code[result - 1] as? ReferenceInstruction)?.reference as? MethodReference)?.returnType != "Ljava/util/ArrayList;"
        ) {
            throw PatchException("Row list not found")
        }
        val list = (code[result] as OneRegisterInstruction).registerA
        val rowType = ((code[array] as ReferenceInstruction).reference as TypeReference).type.removePrefix("[")

        // Follow each string id all the way into a row, so nothing is picked by position:
        // const id -> label constructor (List, id) -> first argument of the row constructor.
        val labelCalls = match.instructionMatches.map { found ->
            val register = (code[found.index] as OneRegisterInstruction).registerA
            val call = code.getOrNull(found.index + 1)
            val target = (call as? ReferenceInstruction)?.reference as? MethodReference
            // R8 orders the two arguments differently between app versions.
            val types = target?.parameterTypes?.map(CharSequence::toString).orEmpty()
            if (call?.opcode !in DIRECT_CALLS || target?.name != "<init>" || types.sorted() != LABEL_ARGUMENTS ||
                call!!.registers().getOrNull(1 + types.indexOf("I")) != register
            ) {
                throw PatchException("A row's string id does not go straight into a label")
            }
            found.index + 1
        }
        val labelType = labelCalls.map { ((code[it] as ReferenceInstruction).reference as MethodReference).definingClass }
            .toSet().singleOrNull() ?: throw PatchException("The rows' labels are not one type")

        labelCalls.forEach { start ->
            val holders = mutableSetOf(code[start].registers().first())
            val reachesRow = code.drop(start + 1).any { instruction ->
                val target = (instruction as? ReferenceInstruction)?.reference as? MethodReference
                if (instruction.opcode in DIRECT_CALLS && target?.definingClass == rowType && target.name == "<init>" &&
                    instruction.registers().getOrNull(1) in holders
                ) {
                    return@any true
                }
                if (instruction.opcode in OBJECT_MOVES) {
                    val move = instruction as TwoRegisterInstruction
                    if (move.registerB in holders) holders += move.registerA else holders -= move.registerA
                } else if (instruction.opcode.setsRegister()) {
                    val written = (instruction as OneRegisterInstruction).registerA
                    holders -= written
                    if (instruction.opcode.setsWideRegister()) holders -= written + 1
                }
                false
            }
            if (!reachesRow) throw PatchException("A label does not reach a row")
        }

        // The fields are the ones each constructor stores those arguments in.
        val labelField = classDefBy(rowType).fieldStoredFrom(1) { it.firstOrNull() != null }
        val idArgument = labelCalls.map {
            ((code[it] as ReferenceInstruction).reference as MethodReference).parameterTypes.map(CharSequence::toString).indexOf("I")
        }.toSet().singleOrNull() ?: throw PatchException("The labels take their string id in different places")
        val idField = classDefBy(labelType).fieldStoredFrom(1 + idArgument) { it.sorted() == LABEL_ARGUMENTS }
        if (idField.type != "I") throw PatchException("The label does not keep its string id")

        // Each name jumps to its own number, which the switches are asked about.
        val checks = labels.withIndex().joinToString("\n") { (row, label) ->
            """
                const v3, $label
                if-eq v2, v3, :row$row
            """
        }
        val rows = labels.indices.joinToString("\n") {
            """
                :row$it
                const-string v3, "${ROWS[it].second}"
                goto :ask
            """
        }
        match.classDef.addMethod(
            name = "mtndaleDropRows",
            returnType = "Ljava/util/ArrayList;",
            parameters = listOf("Ljava/util/ArrayList;"),
            accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
            smali = """
                invoke-virtual {p0}, Ljava/util/ArrayList;->iterator()Ljava/util/Iterator;
                move-result-object v0
                :next
                invoke-interface {v0}, Ljava/util/Iterator;->hasNext()Z
                move-result v1
                if-eqz v1, :done
                invoke-interface {v0}, Ljava/util/Iterator;->next()Ljava/lang/Object;
                move-result-object v1
                instance-of v2, v1, $rowType
                if-eqz v2, :next
                check-cast v1, $rowType
                iget-object v1, v1, $rowType->${labelField.name}:${labelField.type}
                instance-of v2, v1, $labelType
                if-eqz v2, :next
                check-cast v1, $labelType
                iget v2, v1, $labelType->${idField.name}:I
                $checks
                goto :next
                $rows
                :ask
                invoke-static {v3}, $OPTIONS->hidesRow(Ljava/lang/String;)Z
                move-result v3
                if-eqz v3, :next
                invoke-interface {v0}, Ljava/util/Iterator;->remove()V
                goto :next
                :done
                return-object p0
            """,
        )
        method.addInstructions(
            result + 1,
            """
                invoke-static/range { v$list .. v$list }, ${match.classDef.type}->mtndaleDropRows(Ljava/util/ArrayList;)Ljava/util/ArrayList;
                move-result-object v$list
            """,
        )
    }
}
