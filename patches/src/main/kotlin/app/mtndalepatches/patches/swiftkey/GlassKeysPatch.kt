package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.SWIFTKEY_GLASS_CONFIG
import app.mtndalepatches.patches.common.addMethod
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.bytecodePatch

private const val GLASS = "$SWIFTKEY_RUNTIME/GlassKeys;"
private const val LAYERS = "Landroid/graphics/drawable/LayerDrawable;"
private const val CANVAS = "Landroid/graphics/Canvas;"

/** Builds each key's drawable: the theme's key face, then the letter on it. Its null checks keep these names. */
private object KeyDrawableFactory : Fingerprint(strings = listOf("area", "styleId", "subStyle"))

private val glassMarker = featureMarker(SWIFTKEY_GLASS_CONFIG)

internal val swiftKeyGlassKeys = bytecodePatch {
    dependsOn(glassMarker)
    extendWith("extensions/swiftkey.mpe")

    execute {
        val key = mutableClassDefBy(KeyDrawableFactory.method.returnType)
        check(key.superclass == LAYERS) { "Glass keys: ${key.type} is no longer a LayerDrawable" }
        check(key.methods.none { it.name == "draw" }) { "Glass keys: ${key.type} already draws itself" }

        // The key drawable draws its layers itself unless the extension has drawn a glass face.
        key.addMethod("draw", listOf(CANVAS), "V", 1, """
            invoke-static {p0, p1}, $GLASS->draw($LAYERS$CANVAS)Z
            move-result v0
            if-nez v0, :done
            invoke-super {p0, p1}, $LAYERS->draw($CANVAS)V
            :done
            return-void
        """)
    }
}
