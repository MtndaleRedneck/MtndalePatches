## 1.0.0-dev.6 (2026-12-25)

Fixed:
- GitHub: settings files exported by dev.5 import again, and the old Favorites and Shortcuts choice carries over.

Added:
- GitHub: Home page layout, to reorder and hide Home sections. Empty sections take no space.
- GitHub: haptic feedback on taps, under Appearance. Off by default.
- A blue dot marks new settings until you see them.

Changed:
- GitHub: changed how a second tap on the Profile tab is handled, aimed at the jump back to Home.
- Both apps: Mtndale switches are GitHub blue, and arrows are plain chevrons without circles.
- One Mtndale Patches patch per app in Morphe Manager. Each feature has its own switch inside the app. The old patch names show once as no longer offered.
- Import / export settings is at the top of the Mtndale Patches screen.

## 1.0.0-dev.5 (2026-12-25)

Fixed:
- GitHub: tapping the Profile tab no longer crashes the app.
- Both apps: in the crash pop-up, only the details scroll. Close, Copy, and Report on GitHub stay visible.

## 1.0.0-dev.4 (2026-12-25)

Added:
- GitHub: AMOLED black, app font and code font, full-screen images, Profile tab, Hide Copilot, analytics off, issue forms in the app, file and release downloads, and an Experimental screen with more features. Settings are grouped into folders.
- SwiftKey: switches for the toolbar in password fields and for turning off usage telemetry. Both start off.
- Both apps: after a crash, a pop-up shows the details with Copy and Report on GitHub. It has its own switch, on by default.
- GitHub: Hide Home Favorites and Shortcuts, and zoom for repository images, are now switches on the Mtndale Patches screen. The older fold-code and issue-form patches were removed in favor of their switchable versions.
- Each Copilot and download feature has its own switch.
- File downloads are read inside the app, so the account token is never handed to Android's download manager.
- Branch deletion lists the branches to delete and waits until the default branch is known.

## 1.0.0-dev.3 (2026-12-25)

Added:
- A Mtndale Patches screen in GitHub, with the version, Morphe Manager, repository, and issues links.

Changed:
- All patch settings in SwiftKey and GitHub are on the Mtndale Patches screen, at the top of Settings.
- SwiftKey settings pick up a light or dark change made on the Mtndale Patches screen.

## 1.0.0-dev.2 (2026-12-25)

Fixed:
- GitHub no longer crashes when opening Settings.

Changed:
- Shorter, plainer patch descriptions.

## 1.0.0-dev.1 (2026-12-25)

The first release: one Morphe source with patches for SwiftKey and GitHub.

Added:
- SwiftKey: open the clipboard by holding the emoji key, or from the icon beside the suggestions.
- SwiftKey: hide optional AI extras such as Copilot, Bing, and AI stickers.
- SwiftKey: a patch settings screen.
- GitHub (optional): dim read notifications, fold long code blocks, hide Home Favorites and Shortcuts, open issue forms in a browser tab, and zoom repository images.
- SwiftKey and GitHub: import and export patch settings.
