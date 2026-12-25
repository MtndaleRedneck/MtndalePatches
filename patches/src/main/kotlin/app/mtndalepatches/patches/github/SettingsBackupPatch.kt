package app.mtndalepatches.patches.github

import app.mtndalepatches.patches.common.GITHUB_BACKUP_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.patch.patch

private val installedBackup = featureMarker(GITHUB_BACKUP_CONFIG)

@Suppress("unused")
val githubSettingsBackup = patch(
    description = "Saves and restores patch settings.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(githubPatchSettings, githubScreen("GitHubSettingsBackup", "Import / export settings"), installedBackup)
}
