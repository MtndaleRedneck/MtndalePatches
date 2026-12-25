package app.mtndalepatches.extension.settings;

/** Pure host checks for the state retained inside SettingsBackupActivity.Work. */
public final class BackupPickerLifecycleSmoke {
    private static int checks;
    private static void check(boolean passed) {
        checks++;
        if (!passed) throw new AssertionError("picker check " + checks);
    }
    public static void main(String[] args) {
        var initial = new BackupPickerState();
        int old = initial.begin(BackupPickerState.IMPORT);
        check(old != 0 && initial.pending());
        check(initial.begin(BackupPickerState.EXPORT) == 0);
        check(!initial.clearRecoveredOnFocus());

        // Construct state from saved values as a new process would do. An intervening rotation
        // reuses precisely this object because it is a final field on retained Work.
        var recreated = new BackupPickerState();
        recreated.restore(initial.operation(), initial.requestCode());
        var retainedByRotation = recreated;
        var retainedBySecondRotation = retainedByRotation;
        check(retainedBySecondRotation.pending());
        check(retainedBySecondRotation.accept(old + 123) == 0);
        check(retainedBySecondRotation.clearRecoveredOnFocus());
        check(!retainedBySecondRotation.pending() && retainedBySecondRotation.requestCode() == 0);
        check(!retainedBySecondRotation.clearRecoveredOnFocus());

        int fresh = retainedBySecondRotation.begin(BackupPickerState.EXPORT);
        check(fresh > old && retainedBySecondRotation.pending());
        check(retainedBySecondRotation.accept(old) == 0 && retainedBySecondRotation.pending());
        check(retainedBySecondRotation.accept(fresh) == BackupPickerState.EXPORT);
        check(!retainedBySecondRotation.pending());
        check(retainedBySecondRotation.accept(fresh) == 0);

        var completedBeforeFocus = new BackupPickerState();
        completedBeforeFocus.restore(BackupPickerState.IMPORT, fresh + 100);
        check(completedBeforeFocus.accept(fresh + 100) == BackupPickerState.IMPORT);
        check(!completedBeforeFocus.clearRecoveredOnFocus());
        check(completedBeforeFocus.begin(BackupPickerState.EXPORT) > fresh + 100);
        completedBeforeFocus.clear();
        completedBeforeFocus.restore(17, fresh + 100);
        check(!completedBeforeFocus.pending());
        completedBeforeFocus.restore(BackupPickerState.IMPORT, 2);
        check(!completedBeforeFocus.pending());
        completedBeforeFocus.restore(BackupPickerState.IMPORT, 0x7FFF);
        check(completedBeforeFocus.clearRecoveredOnFocus());
        check(completedBeforeFocus.begin(BackupPickerState.IMPORT) == 0);
        System.out.println("Picker state: " + checks + " checks passed; Activity/device behavior is untested.");
    }
}
