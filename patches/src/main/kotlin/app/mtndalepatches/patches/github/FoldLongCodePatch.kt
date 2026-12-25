package app.mtndalepatches.patches.github

import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.rawResourcePatch

private object FoldAssets {
    fun text(name: String): String = checkNotNull(javaClass.getResourceAsStream("/github/$name"))
        .bufferedReader(Charsets.UTF_8).use { it.readText() }
}

private val codeFoldAssets = rawResourcePatch {
    execute {
        val javascript = this["assets/webview/markdown.js"]
        val stylesheet = this["assets/webview/markdown.css"]
        val original = javascript.readText()
        val cacheGate = "content.innerHTML === html && content.getAttribute('overridePos') === overridePos"
        val postLoad = "    this._didLoad()\n    this._updateHeight()"
        check(original.split(cacheGate, limit = 3).size == 2)
        check(original.split(postLoad, limit = 3).size == 2)
        val updated = original.replace(
            cacheGate,
            "(content.innerHTML === html || mtndaleCodeBlocks.matchesDecorated(content, id, html)) && content.getAttribute('overridePos') === overridePos",
        ).replace(
            postLoad,
            "    this._didLoad()\n    mtndaleCodeBlocks.restoreState(content, id, html, content.innerHTML === html)\n    this._updateHeight()",
        )
        javascript.writeText(FoldAssets.text("long-code-fold.js") + "\n\n" + updated)
        stylesheet.appendText("\n\n" + FoldAssets.text("long-code-fold.css"))
    }
}

@Suppress("unused")
val githubFoldLongCode = patch(
    name = "Fold long code blocks",
    description = "Keeps long code blocks compact in rendered Markdown, with an in-place button to show the full source.",
    default = false,
) {
    compatibleWith(GITHUB_ANDROID)
    category("Code and files")
    dependsOn(codeFoldAssets)
}
