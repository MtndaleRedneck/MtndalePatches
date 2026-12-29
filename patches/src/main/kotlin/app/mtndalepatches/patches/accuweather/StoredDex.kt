package app.mtndalepatches.patches.accuweather

import app.morphe.patcher.patch.bytecodePatch

/**
 * Stores the patched app's code uncompressed, as the original app does. Android starts an app much slower when it
 * has to unpack the code first. The patcher only does this for apps that ask for it in their manifest, so its own
 * answer to that question is changed here: the manifest stays as it is, and so does how Android runs the app.
 * The answer is found by its type, because a minified patcher renames it. If it cannot be changed the app is
 * patched as before.
 */
internal val storedDex = bytecodePatch {
    execute {
        runCatching {
            packageMetadata.javaClass.declaredFields
                .single { it.type == Boolean::class.javaPrimitiveType }
                .apply { isAccessible = true }
                .setBoolean(packageMetadata, true)
        }.onFailure {
            java.util.logging.Logger.getLogger("MtndalePatches").warning("Code stays compressed: $it")
        }
    }
}
