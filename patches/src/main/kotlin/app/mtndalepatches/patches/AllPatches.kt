package app.mtndalepatches.patches

import app.fakh.patches.github.accentContributionsPatch
import app.fakh.patches.github.addCollapsibleSectionPatch
import app.fakh.patches.github.addHtmlPreviewMenuPatch
import app.fakh.patches.github.addSvgPreviewMenuPatch
import app.fakh.patches.github.addTablePatch
import app.fakh.patches.github.collapseBotAndAgentCommentsPatch
import app.fakh.patches.github.conventionalCommitsPatch
import app.fakh.patches.github.deleteBranchesPatch
import app.fakh.patches.github.dimBotsAndAgentsPatch
import app.fakh.patches.github.disableAnalyticsPatch
import app.fakh.patches.github.disableEditorWrappingPatch
import app.fakh.patches.github.drawMermaidDiagramsPatch
import app.fakh.patches.github.findOnPagePatch
import app.fakh.patches.github.foldLongCodeBlocksPatch
import app.fakh.patches.github.fontSizePatch
import app.fakh.patches.github.fontStylePatch
import app.fakh.patches.github.hideAgentSessionButtonPatch
import app.fakh.patches.github.hideCopilotDisclaimerPatch
import app.fakh.patches.github.hideDiffSignsPatch
import app.fakh.patches.github.hideLowQualityCommentsPatch
import app.fakh.patches.github.hideOrganizationsPatch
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
import app.fakh.patches.github.swipeNavigationTabsPatch
import app.morphe.patcher.patch.patch
import app.mtndalepatches.patches.common.githubCrashReports
import app.mtndalepatches.patches.common.swiftKeyCrashReports
import app.mtndalepatches.patches.github.GITHUB_ANDROID
import app.mtndalepatches.patches.github.githubHaptics
import app.mtndalepatches.patches.github.githubDimReadNotifications
import app.mtndalepatches.patches.github.githubPatchSettings
import app.mtndalepatches.patches.github.githubHideHomeSections
import app.mtndalepatches.patches.github.githubRepositoryImageZoom
import app.mtndalepatches.patches.github.githubSettingsBackup
import app.mtndalepatches.patches.swiftkey.SWIFTKEY
import app.mtndalepatches.patches.swiftkey.swiftKeyClipboardShortcuts
import app.mtndalepatches.patches.swiftkey.swiftKeyGlassKeys
import app.mtndalepatches.patches.swiftkey.swiftKeyHideAiExtras
import app.mtndalepatches.patches.swiftkey.swiftKeyThemeColor
import app.mtndalepatches.patches.swiftkey.swiftKeyHideTranslateChip
import app.mtndalepatches.patches.swiftkey.swiftKeyHideMapChips
import app.mtndalepatches.patches.swiftkey.swiftKeyEmojiPanel
import app.mtndalepatches.patches.swiftkey.swiftKeyPasswordToolbar
import app.mtndalepatches.patches.swiftkey.swiftKeyPatchSettings
import app.mtndalepatches.patches.swiftkey.swiftKeySaveWord
import app.mtndalepatches.patches.swiftkey.swiftKeyTelemetrySwitch
import app.mtndalepatches.patches.swiftkey.swiftKeyToolbarCount
import app.mtndalepatches.patches.swiftkey.swiftKeyUndoRedo

// One patch per area, as RVX lists them. Most features also have their own switch inside the app.

@Suppress("unused")
val githubCore = patch(
    name = "Mtndale Patches",
    description = "Adds the Mtndale Patches screen to GitHub settings, with settings import and export, and crash reports.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        githubSettingsBackup,
        githubCrashReports,
    )
}

@Suppress("unused")
val githubTheme = patch(
    name = "Theme",
    description = "Adds AMOLED black, Material You, fonts, and icon-only floating buttons.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        pitchBlackPatch,
        materialYouPatch,
        fontSizePatch,
        fontStylePatch,
        iconOnlyButtonsPatch,
    )
}

@Suppress("unused")
val githubHomeComponents = patch(
    name = "Home components",
    description = "Changes the Home page layout, header text, start page, and default search category.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        githubHideHomeSections,
        homeHeaderTextPatch,
        startPagePatch,
        searchDefaultPatch,
    )
}

@Suppress("unused")
val githubNavigationComponents = patch(
    name = "Navigation bar components",
    description = "Changes the tabs, swiping between them, labels, the glass bar, and bar size.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        navigationBarTabsPatch,
        hideNavigationBarLabelsPatch,
        liquidGlassNavigationBarPatch,
        smallerNavigationBarPatch,
        swipeNavigationTabsPatch,
    )
}

@Suppress("unused")
val githubCopilotAnalytics = patch(
    name = "Copilot and analytics",
    description = "Hides the Copilot button and disclaimer, and turns off analytics.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        hideAgentSessionButtonPatch,
        hideCopilotDisclaimerPatch,
        disableAnalyticsPatch,
    )
}

@Suppress("unused")
val githubIssueComponents = patch(
    name = "Issue and pull request components",
    description = "Adds conventional commits, header labels, sorting, base branch, exact time, and issue forms.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        conventionalCommitsPatch,
        showLabelsInHeaderPatch,
        sortByRecentlyUpdatedPatch,
        showBaseBranchPatch,
        showExactTimePatch,
        issueFormsPatch,
    )
}

@Suppress("unused")
val githubCommentComponents = patch(
    name = "Comment components",
    description = "Changes how bot and low-quality comments, hidden comment previews, mentions, short links, collapsible sections, and tables show.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        collapseBotAndAgentCommentsPatch,
        dimBotsAndAgentsPatch,
        hideLowQualityCommentsPatch,
        previewHiddenCommentsPatch,
        showMentionAvatarsPatch,
        shortenGitHubLinksPatch,
        addCollapsibleSectionPatch,
        addTablePatch,
    )
}

@Suppress("unused")
val githubCodeComponents = patch(
    name = "Code components",
    description = "Adds tab width, whitespace marks, diff signs, editor wrapping, code links, and code folding.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        overrideTabWidthPatch,
        showWhitespaceMarksPatch,
        hideDiffSignsPatch,
        disableEditorWrappingPatch,
        linkifyCodePatch,
        foldLongCodeBlocksPatch,
    )
}

@Suppress("unused")
val githubRepositoryComponents = patch(
    name = "Repository components",
    description = "Changes the repository menu and age, buttons, find on page, branches, commit tags, release swipe, and counts.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        showRepositoryAgePatch,
        repositoryMenuPatch,
        iconOnlyRepositoryButtonsPatch,
        findOnPagePatch,
        pinImportantBranchesPatch,
        pinRecentBranchesPatch,
        deleteBranchesPatch,
        showTagsOnCommitsPatch,
        releaseSwipePatch,
        showForkCountPatch,
        hideZeroCountsPatch,
    )
}

@Suppress("unused")
val githubProfileComponents = patch(
    name = "Profile components",
    description = "Adds the follows-you note, join date, location links, and the contribution graph.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        showFollowsYouPatch,
        showJoinDatePatch,
        linkifyLocationPatch,
        showContributionsPatch,
        accentContributionsPatch,
        hideOrganizationsPatch,
    )
}

@Suppress("unused")
val githubNotificationComponents = patch(
    name = "Notification components",
    description = "Bolds unread notifications and dims read ones.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        githubDimReadNotifications,
    )
}

@Suppress("unused")
val githubLinkHandling = patch(
    name = "Link handling",
    description = "Opens pull requests from review links, and returns to the repository from links.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        openPullRequestFromReviewPatch,
        returnToRepositoryPatch,
    )
}

@Suppress("unused")
val githubDownloadCounts = patch(
    name = "Download counts",
    description = "Shows how many times each release file was downloaded.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        showAssetDownloadCountPatch,
    )
}

@Suppress("unused")
val githubFileViewerComponents = patch(
    name = "File viewer components",
    description = "Adds HTML and SVG preview, image zoom, full-screen images, and Mermaid diagrams.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        addHtmlPreviewMenuPatch,
        addSvgPreviewMenuPatch,
        githubRepositoryImageZoom,
        openImagesPatch,
        drawMermaidDiagramsPatch,
    )
}

@Suppress("unused")
val githubHapticFeedback = patch(
    name = "Haptic feedback",
    description = "Adds haptic feedback to taps.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(
        githubPatchSettings,
        githubHaptics,
    )
}

@Suppress("unused")
val swiftKeyCore = patch(
    name = "Mtndale Patches",
    description = "Adds the Mtndale Patches screen to SwiftKey settings. Required.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(
        swiftKeyPatchSettings,
        swiftKeyCrashReports,
    )
}

@Suppress("unused")
val swiftKeyClipboard = patch(
    name = "Clipboard shortcuts",
    description = "Adds clipboard shortcuts to the suggestion bar and the emoji key.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(
        swiftKeyPatchSettings,
        swiftKeyClipboardShortcuts,
    )
}

@Suppress("unused")
val swiftKeyToolbarComponents = patch(
    name = "Toolbar components",
    description = "Changes which toolbar buttons show, adds undo and redo, and more.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(
        swiftKeyPatchSettings,
        swiftKeyPasswordToolbar,
        swiftKeySaveWord,
        swiftKeyUndoRedo,
        swiftKeyToolbarCount,
        swiftKeyHideTranslateChip,
        swiftKeyHideMapChips,
    )
}

@Suppress("unused")
val swiftKeyAiPrivacy = patch(
    name = "AI and privacy",
    description = "Hides AI extras.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(
        swiftKeyPatchSettings,
        swiftKeyHideAiExtras,
    )
}

@Suppress("unused")
val swiftKeyEmojiPanelGroup = patch(
    name = "Emoji panel",
    description = "Adds one emoji tab with locked emoji, and can remove stickers and the camera.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(
        swiftKeyPatchSettings,
        swiftKeyEmojiPanel,
    )
}

@Suppress("unused")
val swiftKeyGlass = patch(
    name = "Glass keys",
    description = "Adds a choice of glass looks for the keys, off until picked. Needs key borders on.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(
        swiftKeyPatchSettings,
        swiftKeyThemeColor,
        swiftKeyGlassKeys,
    )
}

@Suppress("unused")
val swiftKeyTelemetry = patch(
    name = "Telemetry",
    description = "Adds a switch that stops SwiftKey's usage records and Adjust tracking.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(
        swiftKeyPatchSettings,
        swiftKeyTelemetrySwitch,
    )
}
