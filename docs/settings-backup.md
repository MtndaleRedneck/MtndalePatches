# Settings backup

SwiftKey Patch settings and GitHub Settings each offer **Import / export settings**. The file contains app-specific patch options, not ordinary app settings, account data, clipboard content, or the patch selections made in Morphe Manager. The Android document picker controls where you save or open it.

- The app only backs up switches present in this installation. To restore a file that contains switches from a different patch selection, first install an app build with the same patches selected.
- SwiftKey only includes the settings appearance if you explicitly chose light or dark. A backup created while following the system has no appearance entry and leaves the destination's appearance unchanged.
- Import shows the changes before applying them. Only the listed changes are saved. Missing keys are left alone. Export and import do not silently copy anything to the clipboard.
- Leave the backup screen to cancel a pending file operation. An interrupted import cannot apply settings; an unconfirmed export may leave an incomplete file at the chosen location. No long-lived permission to the file is retained.
- The current JSON format is `mtndale-patch-settings-1`. Future changes to the meaning of a key need an explicit schema revision and migration rather than quietly reinterpreting an older backup.
