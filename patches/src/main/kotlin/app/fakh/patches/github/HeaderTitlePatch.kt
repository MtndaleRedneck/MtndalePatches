/*
 * Copyright 2026 MtndaleRedneck
 * SPDX-License-Identifier: GPL-3.0-only
 */

package app.fakh.patches.github

import app.fakh.patches.shared.methodsWith
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.literal
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.mutableClassDefBy
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/** How far the first list item is scrolled, mapped to a quarter of it: the float the app divides by. */
private const val FOUR = 0x40800000L

/**
 * The title of a collapsing top bar slides in from below by a quarter of the scroll, so a page that only scrolls a
 * little leaves it half drawn under the bar. Shows it whole once a third of the bar's height has scrolled by, and not
 * at all before that.
 */
internal val wholeHeaderTitlePatch = bytecodePatch {
    execute {
        val (owner, found) = methodsWith(literal(FOUR)) { method, _ ->
            val opcodes = method.implementation?.instructions?.map { it.opcode }.orEmpty()
            method.parameterTypes.size == 2 && method.returnType == "Ljava/lang/Object;" &&
                opcodes.count { it == Opcode.DIV_FLOAT_2ADDR } == 2 && Opcode.SUB_INT in opcodes &&
                Opcode.IF_LEZ in opcodes
        }.singleOrNull() ?: throw PatchException("Top bar title slide not found")

        val method = mutableClassDefBy(owner).methods.single {
            it.name == found.name && it.parameterTypes == found.parameterTypes
        }
        val instructions = method.implementation!!.instructions.toList()
        val at = instructions.indices.firstOrNull { index ->
            instructions[index].opcode == Opcode.IF_LEZ && instructions[index + 1].opcode == Opcode.INT_TO_FLOAT
        } ?: throw PatchException("Top bar height check not found")
        val height = (instructions[at] as OneRegisterInstruction).registerA
        val zero = (instructions[at - 1] as OneRegisterInstruction).registerA
        val offset = (instructions[at - 2] as OneRegisterInstruction).registerA
        val stateAt = (at until instructions.size).first { instructions[it].opcode == Opcode.CHECK_CAST }
        val setAt = (stateAt until instructions.size).first { instructions[it].opcode == Opcode.INVOKE_VIRTUAL }
        val state = (instructions[stateAt] as OneRegisterInstruction).registerA
        val stateType = (instructions[stateAt] as ReferenceInstruction).reference
        val set = (instructions[setAt] as ReferenceInstruction).reference as MethodReference
        val unit = (instructions[setAt + 1] as OneRegisterInstruction).registerA
        // The continuation parameter is not read on this path.
        val scratch = method.implementation!!.registerCount - 1
        if (instructions[at - 1].opcode != Opcode.CONST_4 || instructions[setAt + 1].opcode != Opcode.RETURN_OBJECT ||
            (instructions[setAt] as FiveRegisterInstruction).registerC != state ||
            scratch in listOf(height, zero, offset, state, unit) || scratch > 15
        ) {
            throw PatchException("Top bar title slide has an unexpected shape")
        }

        method.addInstructionsWithLabels(
            at,
            """
                div-int/lit8 v$scratch, v$height, 3
                if-lt v$offset, v$scratch, :hide
                const/4 v$zero, 0
                goto :set
                :hide
                move v$zero, v$height
                :set
                check-cast v$state, $stateType
                invoke-virtual { v$state, v$zero }, $set
                return-object v$unit
            """,
        )
    }
}
