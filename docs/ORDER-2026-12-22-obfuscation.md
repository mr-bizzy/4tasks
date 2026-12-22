# Order: 4Tasks meets Play's code-optimisation threshold (0.1.20, 151244)

PM order, 2026-12-22, owner's yes. Work only in the worktree `4tasks-impl`, branch `r8-0120` from
main (3bdff027dd). `JAVA_HOME=/opt/android-studio/jbr`. Emulator only, never the owner's devices,
push nothing.

## Why

Play Console, Production, release 151242: "DEX code optimisation is below our threshold.
Obfuscation (0%). Percentages under 25% in any category may impact visibility and publishing.
Fix by Feb 2027." Cause in the repo: `app/proguard.pro` line 1 `-dontobfuscate`, line 3
`-keep class org.tasks.** { *; }`; `gradle.properties` has `android.enableR8.fullMode=false`.

## 1. What to do

1.1 Remove `-dontobfuscate`. Replace the blanket `-keep class org.tasks.** { *; }` by the narrow
rules the app really needs (things reached by reflection, by name from XML or manifests, Room,
Hilt, kotlinx.serialization, Parcelable, enums by name, the upgrade steps, the 4Link provider,
WorkManager workers, widgets). Find them by building and running, not by guessing wide.

1.2 Leave `fullMode` as it is unless obfuscation alone does not reach the threshold; say what you
measured. Measure the result: share of classes and members renamed, from `mapping.txt` against
the dex (state the method), before and after. Target well above 25 % in each category Play names.

1.3 Keep `mapping.txt` for each release build: say where it is written, so I can upload it with
the bundle. No change to what the app does. The source stays public (GPL-3.0): obfuscation of the
binary does not change that; do not touch the licence notices or the source link.

1.4 Version 0.1.20 (151244). The name carries no "-beta" (already so on main; check the built
APK with aapt2).

## 2. Proof, on the RELEASE build on the emulator

Install the release APK over a 0.1.19 release install that holds data (lists, tasks with
reminders, a recurring task, tags, a filter, a CalDAV account against the test server if the
repo's notes give one, a widget on the home screen, a backup file). Then: the data is all there;
add, edit, complete, delete; a reminder fires; the widget draws and opens a task; Settings every
tab opens; Save backup and Restore work; "Apps allowed to use 4Tasks" opens and a 4Link call from
the Echo test app is answered; no crash in logcat (filter on the package). Unit tests green.
Report what you ran and what you did not, and every keep rule you added with its reason.
