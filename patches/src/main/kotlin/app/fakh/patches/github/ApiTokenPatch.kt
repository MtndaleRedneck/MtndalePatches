/*
 * Copyright 2026 amfakh
 * SPDX-License-Identifier: GPL-3.0-only
 */

package app.fakh.patches.github

import app.morphe.patcher.methodCall
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val API_TOKEN = "Lapp/fakh/extension/github/ApiToken;"

/** Whether the call hands an account's request over to be signed with its token. */
private fun MethodReference.signsFor(returnType: String) =
    this.returnType == returnType && parameterTypes.any { it.startsWith("Lcom/github/account/") }

/** The first two object fields the method reads. */
private fun Method.firstReads() = implementation?.instructions?.filter { it.opcode == Opcode.IGET_OBJECT }?.take(2)
    ?.map { (it as ReferenceInstruction).reference as FieldReference }.orEmpty()

/**
 * The OkHttp interceptor of an account. It starts by reading the request from the chain and the address from the
 * request, checks the host against the set of the account's own API hosts and has a shared method send the request
 * with `Authorization: Bearer <token>`.
 */
private object ApiHostInterceptorFingerprint : Fingerprint(
    // Narrows the search to methods that ask a set, through the patcher's index.
    filters = listOf(methodCall(definingClass = "Ljava/util/Set;", name = "contains")),
    custom = { method, _ ->
        val calls = method.implementation?.instructions
            ?.mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }.orEmpty()
        val reads = method.firstReads()
        method.parameterTypes.size == 1 && reads.size == 2 &&
            reads[0].definingClass == method.parameterTypes.single().toString() &&
            reads[1].definingClass == reads[0].type &&
            calls.any { it.definingClass == "Ljava/util/Set;" && it.name == "contains" } &&
            calls.any { it.signsFor(method.returnType) }
    },
)

/** Hands the extension the account's API token each time the app signs a request with it. */
internal val apiTokenPatch = bytecodePatch {
    extendWith("extensions/github.mpe")

    execute {
        val interceptor = ApiHostInterceptorFingerprint.method
        val reading = interceptor.implementation!!.instructions.toList()
        val reads = interceptor.firstReads()
        val call = reading.mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }
            .first { it.signsFor(interceptor.returnType) }
        val signer = mutableClassDefBy(call.definingClass).methods.single {
            it.name == call.name && it.returnType == call.returnType &&
                it.parameterTypes.map(CharSequence::toString) == call.parameterTypes.map(CharSequence::toString)
        }
        val instructions = signer.implementation!!.instructions.toList()
        val bearerAt = instructions.indexOfFirst {
            ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "Bearer "
        }
        check(bearerAt >= 0) { "API token: the signer no longer builds a Bearer header" }
        val headerAt = (bearerAt + 1 until instructions.size).firstOrNull { index ->
            val ref = (instructions[index] as? ReferenceInstruction)?.reference as? MethodReference
            instructions[index].opcode == Opcode.INVOKE_VIRTUAL && ref != null &&
                ref.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;", "Ljava/lang/String;")
        } ?: throw PatchException("Authorization header call not found")
        val token = instructions.subList(bearerAt, headerAt).firstOrNull {
            ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "append"
        } as? FiveRegisterInstruction ?: throw PatchException("API token not found")
        // The register of the header's value is free once the header is set.
        val scratch = (instructions[headerAt] as FiveRegisterInstruction).registerE
        if (scratch == token.registerD) throw PatchException("No free register at the Authorization header")
        val request = signer.parameterTypes.indexOfFirst { it.toString() == reads[0].type }
        if (request < 0) throw PatchException("Signed request not found")
        signer.addInstructions(
            headerAt + 1,
            """
                iget-object v$scratch, p$request, ${reads[1].smali}
                invoke-static { v${token.registerD}, v$scratch }, $API_TOKEN->captureAuth(Ljava/lang/String;Ljava/lang/Object;)V
            """,
        )
    }
}
