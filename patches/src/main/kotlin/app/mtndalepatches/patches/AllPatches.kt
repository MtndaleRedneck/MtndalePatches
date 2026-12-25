package app.mtndalepatches.patches

import app.fakh.patches.github.accentContributionsPatch
import app.fakh.patches.github.addCollapsibleSectionPatch
import app.fakh.patches.github.addFileDownloadMenuPatch
import app.fakh.patches.github.addHtmlPreviewMenuPatch
import app.fakh.patches.github.addTablePatch
import app.fakh.patches.github.collapseBotAndAgentCommentsPatch
import app.fakh.patches.github.conventionalCommitsPatch
import app.fakh.patches.github.deleteBranchesPatch
import app.fakh.patches.github.dimBotsAndAgentsPatch
import app.fakh.patches.github.disableAnalyticsPatch
import app.fakh.patches.github.disableEditorWrappingPatch
import app.fakh.patches.github.downloadAssetsNativelyPatch
import app.fakh.patches.github.drawMermaidDiagramsPatch
import app.fakh.patches.github.findOnPagePatch
import app.fakh.patches.github.foldLongCodeBlocksPatch
import app.fakh.patches.github.fontSizePatch
import app.fakh.patches.github.fontStylePatch
import app.fakh.patches.github.hideAgentSessionButtonPatch
import app.fakh.patches.github.hideCopilotDisclaimerPatch
import app.fakh.patches.github.hideDiffSignsPatch
import app.fakh.patches.github.hideLowQualityCommentsPatch
import app.fakh.patches.github.hideNavigationBarLabelsPatch
import app.fakh.patches.github.hideZeroCountsPatch
import app.fakh.patches.github.homeHeaderTextPatch
import app.fakh.patches.github.iconOnlyButtonsPatch
import app.fakh.patches.github.iconOnlyRepositoryButtonsPatch
import app.fakh.patches.github.issueFormsPatch
import app.fakh.patches.github.linkifyCodePatch
import app.fakh.patches.github.linkifyLocationPatch
import app.fakh.patches.github.liquidGlassNavigationBarPatch
import app.fakh.patches.github.materialYouPatch
import app.fakh.patches.github.navigationBarRightPatch
import app.fakh.patches.github.navigationBarTabsPatch
import app.fakh.patches.github.openImagesPatch
import app.fakh.patches.github.openPullRequestFromReviewPatch
import app.fakh.patches.github.overrideTabWidthPatch
import app.fakh.patches.github.pinImportantBranchesPatch
import app.fakh.patches.github.pinRecentBranchesPatch
import app.fakh.patches.github.pitchBlackPatch
import app.fakh.patches.github.previewHiddenCommentsPatch
import app.fakh.patches.github.releaseSwipePatch
import app.fakh.patches.github.repositoryMenuPatch
import app.fakh.patches.github.returnToRepositoryPatch
import app.fakh.patches.github.searchDefaultPatch
import app.fakh.patches.github.shortenGitHubLinksPatch
import app.fakh.patches.github.showAssetDownloadCountPatch
import app.fakh.patches.github.showBaseBranchPatch
import app.fakh.patches.github.showContributionsPatch
import app.fakh.patches.github.showExactTimePatch
import app.fakh.patches.github.showFollowsYouPatch
import app.fakh.patches.github.showForkCountPatch
import app.fakh.patches.github.showJoinDatePatch
import app.fakh.patches.github.showLabelsInHeaderPatch
import app.fakh.patches.github.showMentionAvatarsPatch
import app.fakh.patches.github.showRepositoryAgePatch
import app.fakh.patches.github.showTagsOnCommitsPatch
import app.fakh.patches.github.showWhitespaceMarksPatch
import app.fakh.patches.github.smallerNavigationBarPatch
import app.fakh.patches.github.sortByRecentlyUpdatedPatch
import app.fakh.patches.github.startPagePatch
import app.morphe.patcher.patch.patch
import app.mtndalepatches.patches.common.githubCrashReports
import app.mtndalepatches.patches.common.swiftKeyCrashReports
import app.mtndalepatches.patches.github.GITHUB_ANDROID
import app.mtndalepatches.patches.github.githubHaptics
import app.mtndalepatches.patches.github.githubDimReadNotifications
import app.mtndalepatches.patches.github.githubHideHomeSections
import app.mtndalepatches.patches.github.githubRepositoryImageZoom
import app.mtndalepatches.patches.github.githubSettingsBackup
import app.mtndalepatches.patches.swiftkey.SWIFTKEY
import app.mtndalepatches.patches.swiftkey.swiftKeyClipboardShortcuts
import app.mtndalepatches.patches.swiftkey.swiftKeyHideAiExtras
import app.mtndalepatches.patches.swiftkey.swiftKeyPasswordToolbar
import app.mtndalepatches.patches.swiftkey.swiftKeyPatchSettings
import app.mtndalepatches.patches.swiftkey.swiftKeyTelemetrySwitch

// Morphe Manager lists one patch per app. Every feature has its own switch inside the app, so nothing needs
// choosing here. The parts have no names, which keeps them out of the list; they run in this order.

@Suppress("unused")
val githubPatches = patch(
    name = "Mtndale Patches",
    description = "All Mtndale features for GitHub. Turn each one on or off in the app under Settings, Mtndale Patches.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubHaptics,
        pitchBlackPatch,
        findOnPagePatch,
        addHtmlPreviewMenuPatch,
        addCollapsibleSectionPatch,
        addFileDownloadMenuPatch,
        addTablePatch,
        collapseBotAndAgentCommentsPatch,
        conventionalCommitsPatch,
        githubCrashReports,
        searchDefaultPatch,
        deleteBranchesPatch,
        dimBotsAndAgentsPatch,
        githubDimReadNotifications,
        disableAnalyticsPatch,
        disableEditorWrappingPatch,
        downloadAssetsNativelyPatch,
        drawMermaidDiagramsPatch,
        foldLongCodeBlocksPatch,
        fontSizePatch,
        fontStylePatch,
        accentContributionsPatch,
        hideDiffSignsPatch,
        hideAgentSessionButtonPatch,
        hideCopilotDisclaimerPatch,
        githubHideHomeSections,
        hideLowQualityCommentsPatch,
        hideNavigationBarLabelsPatch,
        hideZeroCountsPatch,
        homeHeaderTextPatch,
        iconOnlyButtonsPatch,
        iconOnlyRepositoryButtonsPatch,
        navigationBarRightPatch,
        linkifyCodePatch,
        linkifyLocationPatch,
        liquidGlassNavigationBarPatch,
        materialYouPatch,
        navigationBarTabsPatch,
        openImagesPatch,
        issueFormsPatch,
        openPullRequestFromReviewPatch,
        overrideTabWidthPatch,
        pinImportantBranchesPatch,
        pinRecentBranchesPatch,
        previewHiddenCommentsPatch,
        repositoryMenuPatch,
        returnToRepositoryPatch,
        githubSettingsBackup,
        shortenGitHubLinksPatch,
        showMentionAvatarsPatch,
        showBaseBranchPatch,
        showContributionsPatch,
        showAssetDownloadCountPatch,
        showExactTimePatch,
        showForkCountPatch,
        showFollowsYouPatch,
        showJoinDatePatch,
        showLabelsInHeaderPatch,
        showRepositoryAgePatch,
        showTagsOnCommitsPatch,
        showWhitespaceMarksPatch,
        smallerNavigationBarPatch,
        sortByRecentlyUpdatedPatch,
        startPagePatch,
        releaseSwipePatch,
        githubRepositoryImageZoom,
    )
}

@Suppress("unused")
val swiftKeyPatches = patch(
    name = "Mtndale Patches",
    description = "All Mtndale features for SwiftKey. Turn each one on or off in the app under Settings, Mtndale Patches.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(
        swiftKeyClipboardShortcuts,
        swiftKeyCrashReports,
        swiftKeyHideAiExtras,
        swiftKeyPatchSettings,
        swiftKeyPasswordToolbar,
        swiftKeyTelemetrySwitch,
    )
}
