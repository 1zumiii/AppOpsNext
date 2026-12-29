# Architecture

The project is split by responsibility so Android-version and OEM-specific
behavior stays isolated from UI code.

## Package boundaries

Android code lives under `app/src/main/java/dev/izumi/appopsnext/`.

- `presentation`: Compose screens, reusable components, and screen state.
- `shizuku`: binder lifecycle, authorization, and privileged process launch.
- `nativebackend`: daemon installation, private pipe protocol, and gateway.
- `daemon` (repository root): allowlisted shell process compiled as an ARM64
  Android ELF.
- `appops`: AppOps commands, parsing, mode mapping, and privileged adapters.
- `apps`: installed-application discovery and metadata.
- `templates`: permission template persistence and rule ordering.
- `batch`: batch targets and the executor shared by templates and new-app work.
- `newapps`: installation detection and resumable per-rule policy execution.
- `history`: system-history parsing, refresh scheduling, local snapshots, and
  the saved individual-record archive.
- `monitor`: the experimental access monitor — watch registration over a
  forwarded binder call, per-point reporting settings, event filtering, and
  notifications.
- `update`: release check against the GitHub API, version comparison, and download,
  verification and installation of the update APK.
- `diagnostics`: environment collection, connection reports, and the local log.
- `settings`: Preferences DataStore and typed user settings.
- `model`, `ui`: app-wide data models and the Compose theme.

The `privilege` package holds the working mode (Shizuku or root) and
`PrivilegeAccess`, the single entry point for privileged calls: readiness,
binder forwarding, process launch, and binding the fallback service and the
install watcher. The `root` package holds the libsu root services behind root
mode. The `shizuku` package owns privileged-process lifecycle only. The
`nativebackend` package isolates the deprecated Shizuku remote-process
bootstrap surface and the versioned daemon protocol. The `appops` package owns
command construction, execution results, parsing, and repository state. The
`apps` package owns installed-application discovery and pure search filtering.

The `monitor` package is the one privileged path that does not go through
`PrivilegedAppOpsGateway`. Watch callbacks cannot be delivered over a
request-and-response pipe, so it registers them directly against the AppOps
service through a forwarded binder call and keeps that dependency to itself.
Its registry checks use `PrivilegedAppOpsGateway.getWatchers()` after registration
and every five minutes. A check requires each successfully registered callback
kind to have one unrestricted row under the privileged UID (shell under Shizuku, 0 under
root) covering all selected
operations. This is corroboration, not unique ownership: another privileged client
may own a matching registration, and a matching set cannot prove individual
code-to-name mappings or callback delivery.
Unsupported dumps remain unconfirmed and can be explicitly accepted by the user.
Once a session has matched the registry, a later miss triggers bounded recovery;
a session that never matched falls back to pinging the AppOps binder, because a
miss there may only mean a different dump format. Unreadable registries leave the
monitor running with a visible unconfirmed status. The registry prints
`AppOpsManager`'s internal operation names, which differ from the public names
for a few codes, so `AppOpCodes.registryNameOf()` maps them. Malformed callbacks are logged
once per callback registration and shown in the monitor status, scoped to the live
registration. Notification permission and enabled monitoring channels are needed
for alerts; the experimental page explains this and links to notification settings.

`AppOpsWatchersParser` also joins mode callbacks across the operation, package and
all-callback indices. Those scopes are additive, not an intersection. The snapshot
UI resolves caller UIDs to all visible candidate packages without claiming a unique
owner for shared UIDs or that any specific change was delivered. Refresh failures
clear the old display; snapshot times stay visible. This is not an audit log.

`MonitorLifecycle` serializes registration and cleanup, invalidates sessions
immediately on stop, and orders event publication with clear/stop. Callback
arrival times use a monotonic clock for grouping and a wall clock for display.
Targets must match the installed app's full UID in the current user profile.
Started callbacks report long-running attempts; active is a fallback when the
started watch is unavailable. Counts represent reported events, not exact API
invocations. A full session queue drops events and records it once, rather than
stopping the monitor.

How an access is reported is decided per monitoring point — one package and one
operation — because none of those decisions follow from the callback. A point
carries a reporting interval, a notification override, an outcome filter, and
whether to report only while the application is off screen. Settings outlive
their point: unpicking an operation is not a decision about how it should be
reported. The only suppression nobody configures is a 200 ms window that folds
the platform reporting a single read twice.

`MonitorEventLog` writes down every access that reaches a monitoring point
before any of these settings apply, so what interrupts and what is recorded are
independent. Only a duplicate callback within 200 ms is folded, as for the
notification. Entries are appended in batches every two seconds to a file under
`noBackupFilesDir`, capped at 50,000, and a record cut short by the process
ending is dropped on the next read.

Filters run cheapest first. The outcome filter and the interval are decided in
memory; only an access that would otherwise be reported is worth asking the
platform where the application was running. That question reads the process
state AppOps keeps for the UID, scoped to one package because the unfiltered
dump runs to tens of thousands of lines, and cached briefly so a busy operation
cannot turn into a command per event. Only `top` counts as on screen, so a
foreground service is reported. An unanswerable question reports the access: a
monitor that goes quiet because it could not check something is worse than one
that says a little too much.

`MonitorRestorer` starts the service again while its switch is on and nothing is
watching. It is asked when Shizuku or root becomes ready, when the backend
connects, and when the app comes to the foreground. In root mode the service
starts with the process and waits for root itself, because a foreground service
may start from the background only briefly after boot.

An operation the built-in table lacks is looked up in the platform's table, for
which the session connects the backend first. One that is still unknown is left
out and named on the monitor page. The other operations are watched as usual.
Recovery obtains a fresh service reference without Shizuku's permanent helper
cache, retries at bounded intervals, and stops the service on terminal failure.
The notification channel is fixed by the session preference; alerting is a
separate per-update decision. Callback decoding validates the common prefix
and fixed tail length before consuming it; malformed callbacks are logged once
per registration. Supported old/new tail lengths alone cannot distinguish a
new packet truncated by exactly one integer from a complete old packet.
The `update` package holds the only network access in the app.
Its response reader enforces a 512 KiB byte limit while reading, including
responses without a Content-Length header.

`AppOpsNextApplication` owns every long-lived instance: the single
`PrivilegedServiceClient`, `AppOpsRepository`, `DiagnosticLogRepository`,
`InstalledAppsRepository`, `HistorySnapshotStore`, `HistoryArchiveStore`,
`HistoryArchiveRecorder`, `NewAppPolicyCoordinator`, `AppOpsMonitorController`,
`MonitorEventLog`, and the repositories behind the five Preferences
DataStores (`user_settings`, `permission_templates`,
`history_permission_settings`, `new_app_policy`, `monitor_targets`). The
privileged client is shared by diagnostics and per-app detail ViewModels;
feature ViewModels consume the shared state and repository gateway rather than
starting competing privileged services. Each DataStore has exactly one owning
repository.

## Privileged read path

```text
HomeViewModel
    -> AppOpsRepository
    -> PrivilegedServiceClient
    -> NativeDaemonGateway
    -> private stdin/stdout pipe
    -> appopsnextd (shell UID)
    -> /system/bin/cmd appops
```

In root mode `su` launches the same daemon as UID 0 from its own directory,
`/data/local/tmp/appopsnext-root`, so files written by root never block a later
install under Shizuku. Shizuku launches the native daemon as shell UID 2000, but it does not use the
UserService/app_process loading path. One remote process installs the bundled
ELF atomically under `/data/local/tmp`; a second process runs it with private
stdin/stdout pipe file descriptors. Those unenumerable pipes are the IPC
capability, so no TCP port, Unix-domain socket, or command-line secret is
exposed. The UserService backend remains a fallback when native bootstrap is
unavailable. Backend selection, working modes, and device evidence
are recorded in [Privileged backends](PRIVILEGED_BACKENDS.md).

Both the app and daemon validate package names, operation names, modes, and
command arity. The daemon maps fixed protocol verbs to argument arrays and
never accepts an arbitrary executable or shell fragment. Results return as a
typed `ShellCommandResult`; parsing remains in the regular app process so it
can be unit tested without Shizuku or a device. Large history output travels
through the pipe instead of Binder and is trimmed before further app-layer
processing.

## Safe write proof

The production permission editor runs a bounded transaction:

```text
read and compare the original mode
    -> set the requested typed mode
    -> read and verify the requested mode
    -> restore and verify the original mode after failure
```

`AppOpsNextApplication` owns the shared `AppOpsRepository`. Every repository
also defaults to the same process-wide `AppOpsWriteCoordinator`, so independent
callers cannot interleave writes even if another repository is introduced.
The queue covers the original read/check, write, verification, and restoration.
Manual, batch, and new-app policy callers use `withWriteTransaction` to keep
scope retries (and the manual deny fallback) inside that same queue. Inside the
block, write through its supplied `WriteTransaction`; calling the repository's
standalone write methods there would try to acquire the queue again. Reads can
still run independently. This coordinates this app's writers, not other apps
or system services changing AppOps concurrently.

A `DEFAULT` request resets the record in the selected scope. Missing/default
state in the other scope must never short-circuit that reset or turn its failure
into a reported success.

System default means that no mode is stored. `cmd appops set <PACKAGE> <OP>
default` does not do that: it stores `MODE_DEFAULT` as a mode of its own, and an
operation that is allowed by default, such as `READ_CLIPBOARD`, then counts as
denied. The repository writes the platform's own mode for the operation instead,
which makes Android drop the record, and treats an absent record and that mode
as the same setting. Rollbacks to an absent record do the same, and so do the
comparisons of the change log and the guard. When the platform's table cannot be
read, the literal `default` is written as a last resort.

A write is a success only if it takes effect:

- Android ignores the package mode while a UID mode is set. A package write then
  goes to the UID, or fails as `COVERED_BY_SHARED_UID` when other apps share it.
- Restrictions of runtime-permission operations go to the UID first. Android
  puts a contradicting package mode back shortly after the write.
- Other writes to those operations are read until two reads agree. Allow and
  system default at package scope are read once, since they restrict nothing.
- Allow is met by Foreground where the permission is granted while in use only,
  as Android goes no further.
- A reset at package scope also clears a UID Ignore or Deny, or fails as
  `COVERED_BY_SHARED_UID`. While the permission is not granted, the restriction
  is Android's own and stays. The guard resets only the scope of its rule.
- An operation with a switch op, such as `WIFI_SCAN`, has no mode of its own. A
  write would change the controlling operation, so it is refused
  before anything is written. The app details
  and the permission page show and write the controller instead, and name it in
  the confirmation. Templates do not: a rule never changes an operation it does
  not name.
- Android 16 keeps approximate location available while precise location is.
  From API 36 on, `CompanionRestriction` restricts precise location first if the
  app holds its permission, and puts it back if approximate location cannot be
  restricted. Batches and templates applied by hand add the companion as a
  change of its own (`CompanionBatchTargets`). The confirmation names it. The
  guard and automatic new-app work never add it.
- A restriction of a permission the app does not hold yet is marked
  `awaitingGrant`, because Android replaces it when the user grants the
  permission.

Cancellation before the first possible write propagates without modifying
AppOps. After a possible side effect, the repository retains the queue while
attempting restoration and read-back in `NonCancellable`, then rethrows the
cancellation. Cleanup has a 25-second cooperative timeout; interrupting a stuck
blocking pipe remains the responsibility of the backend. Cancellation cleanup
results, including unconfirmed restoration, go to the application's diagnostic
log even if the requesting screen has gone away.

Once the original value has been confirmed, every later failure path attempts
restoration. Failure state distinguishes “no write occurred,” “restored,” and
“restore could not be confirmed.” The temporary in-app write-test card was
removed after the production editor covered the same path. Subsequent write
validation uses explicitly selected applications on the physical reference
device and independently confirms their state through ADB.

## Application discovery

The app list uses the regular current-user `PackageManager` API and declares
`QUERY_ALL_PACKAGES` because an AppOps manager cannot know target package names
at build time. The manifest suppresses only the dedicated lint policy warning
and records the reason inline; no general lint baseline is used.

`InstalledAppsRepository` performs package and label loading off the main
thread. Search is a pure function in `AppListFilter`, which keeps filtering
testable without Android framework mocks. Selecting a row loads a structured
`PackageOpsSnapshot`. `AppOpDisplayCatalog` then groups duplicate package/UID
entries, attaches localized resource identifiers, applies a common-first
priority, and supports matching the current label, English label, or raw system
operation name. The UI displays exactly one current-locale title and keeps the
raw operation name on a separate lower-emphasis line. Raw shell timing metadata
stays in the snapshot, while the UI formatter displays one largest unit. Usage
within the last minute is shown as “less than one minute.”

The hide-system-apps preference is persisted with Preferences DataStore,
defaults to enabled for new installations, and is combined with application
search inside `AppListViewModel`. Filtering itself remains a pure function.

## Confirmed package and UID writes

Full `cmd appops get <PACKAGE>` output can contain a multi-line UID block where
only its first row has the `Uid mode:` prefix. The repository reads a second
snapshot with `cmd appops get <UID>`, verifies that it matches the prefix of the
package snapshot, and then splits the two scopes. An unexpected OEM layout or
failed UID read falls back to single-operation reads instead of guessing. When
both scopes exist, the effective UID entry is preferred in the display catalog.

The loading state renders known package/UID metadata immediately and uses
skeleton permission rows until the validated snapshot is ready.

A requested change moves through a dedicated ViewModel state machine:

```text
select typed mode
    -> explicit user confirmation
    -> re-read and compare the original mode
    -> write requested mode
    -> read and verify requested mode
```

If the original mode changed after the screen loaded, the transaction stops
without writing. If the write or requested-mode verification fails, the
repository restores the original value and verifies the restoration before it
reports a result. UI code receives typed phases and restoration status rather
than parsing command output.

Package writes use `cmd appops set <PACKAGE> <OP> <MODE>`. UID writes use the
explicit `--uid` variant and show every package returned for that UID before
confirmation. Android may normalize or reject a requested UID mode when it is
coupled to a runtime permission; this is reported as a verification failure,
and the repository restores and verifies the original mode.

Some Android 16 builds derive runtime-permission app ops from the permission
and drop both UID and package writes for them. When an AppOps write for such an
op is rejected, detail edits, batch changes and templates, including the
automatic new-app template, retry through the permission's
`REVOKED_COMPAT` flag with `cmd package set-permission-flags` or
`clear-permission-flags` for the target's user. Setting the flag makes Android
derive `ignore` while the permission stays granted. Clearing it hands the mode
back to Android, which derives `allow` or `foreground` from the grant. The flag
path never grants a permission, is skipped for Deny and Default, and applies to
the whole UID, so it is only used when a UID-scoped write would be. The same
transaction reads `dumpsys package <PACKAGE>` before the change and restores the
flag if the derived UID mode does not verify.

After a confirmed write, only the matching operation row enters a progress
state. A verified result updates that scoped entry in the in-memory snapshot;
the screen does not reload every operation or add a separate success card.
Failures open a modal dialog so the failed phase, restoration status, and
observed mode remain visible regardless of the list's scroll position.

## Maintenance rules

1. User-visible text belongs in Android string resources.
2. AppOp names are persisted as strings; numeric op codes are runtime-only.
3. Shell command construction is centralized and arguments are never assembled
   from unvalidated UI strings.
4. Android-version and OEM differences stay behind adapter interfaces.
5. Parsers and mode mappings require unit tests with captured, anonymized
   fixtures.
6. A write operation must expose the old value, verify the result, and restore
   the original value after a failed change.
7. Placeholder or temporary UI must include visible status text and a searchable
   `TODO` explaining its removal condition.

## Permission templates

`PermissionTemplateRepository` persists user-defined templates in a dedicated
Preferences DataStore through a versioned, unit-tested codec. Rules store the
stable `android:*` operation name, typed mode, and package/UID scope; numeric
operation codes and localized labels never enter persistence. New templates
start with a neutral `default` mode for common privacy operations so creation
does not silently impose a policy. The template editor can then change modes,
change scopes, remove defaults, or add another operation from the centralized
AppOp catalog. Rule order is persisted exactly as the user arranged it; editing
a mode or scope preserves the existing index, new rules append, and long-press
drag-and-drop writes a new order only when the gesture finishes.

## Batch operations

`BatchOperationsViewModel` converts either a selected permission set or a
template/application selection into typed `BatchOperationTarget` values.
`BatchAppOpsExecutor` processes targets sequentially to avoid competing writes
to AppOpsService. Every item uses the same read, typed write, independent
verification, and failure-restoration path as a single edit. The final report
retains every item in target order and is always presented in a modal result
dialog, including when every item succeeds.

## Localization

All user-visible UI strings have Simplified Chinese and English resources.
`ApplicationLanguageManager` uses Android 13+ per-app locales to switch between
system language, `zh-Hans`, and `en`; Android persists the choice and recreates
the activity. Permission labels remain resource identifiers, while stored
templates and AppOps commands continue to use locale-independent stable names.
The manifest locale configuration also exposes the two supported languages to
Android system settings.

## Connection shutdown and interrupted new-app work

Native requests use a serial worker with a 12-second client deadline in addition
to the daemon's own command deadline. Closing invalidates the channel and cancels
the waiter immediately; process destruction runs separately without acquiring
the request lock or writing EXIT to a possibly blocked pipe. A failed native
channel is removed only if it is still the current connection, so an old response
cannot disconnect a replacement backend.

Automatic new-app work persists each rule outcome in the existing, backup-excluded
new-app policy DataStore. Verified successes and terminal failures are skipped
on resume. An unavailable original read stops the pass and leaves that rule and
unattempted rules pending. Unconfirmed restoration is terminal and is never
silently retried. Installation fingerprints and requested mode/scope keep an old
result from satisfying a different installation or changed rule. Notifications
open the persisted rule results through the existing batch result dialog. The
most recent 50 installation reports plus all pending installations are retained.

The connection belongs to the process, not to a screen. When the last screen
closes it stays while the monitor runs, realtime guarding is on, or a temporary
allowance is active. Otherwise it is dropped after 15 seconds, between writes, so
a change that was cut short can still be put back.

A command that finds no connection brings one back first, as long as Shizuku or
root is still there. This never asks for access. It is limited to three attempts
in five minutes, since a backend that connects and then fails every command
would hold each caller for a full timeout. Opening the app or a manual retry
starts the count again. A batch runs a change once more when the connection was
lost during it and the original mode is back in place.

## History refresh lifecycle

Aggregate history retains `rejectCount` and the interval start alongside the end
time. When discrete accesses exist, only the aggregate rejection counts are added;
their access counts and durations are zeroed to avoid duplicate successful accesses.
Android's discrete access section does not supply individual rejection timestamps.
The UI shows separate access/denial counts and explicit aggregate intervals; the
daily chart remains access-only. Snapshot format v2 persists these fields while
reading beta2's v1 snapshots with zero captured denials and unknown interval starts.
Those old snapshots retain their fetch time and can be refreshed normally.

History polling requires a visible history screen, a foreground activity, and an
available backend. Losing any of these conditions cancels the current refresh
and timer. Returning schedules a refresh check: per-operation snapshots less
than five minutes old are reused; manual refresh bypasses this freshness check.
Refresh requests are conflated and never run concurrently. Parsing and event
resolution run on `Dispatchers.Default`.

`AppOpsNextApplication` owns a shared `HistorySnapshotStore`. Each successful
operation read saves resolved events and its fetch timestamp in memory and in a
versioned, bounded binary file under `noBackupFilesDir`. File I/O runs on
`Dispatchers.IO`, with atomic replacement. A corrupt or unsupported file falls
back to empty cache, and write failures leave the in-memory result usable.
Snapshots hydrate before the ViewModel builds the selected permission list, so
reopening the app can show saved results even without a privileged connection.

Snapshots retain system-app events; presentation applies the current selection,
order, and hide-system-apps filter. Each completed operation updates the page.
Failed reads retain the previous snapshot and timestamp alongside an error;
a successful empty result replaces the old snapshot. A missing timestamp marks
an operation that has never loaded, rather than a verified zero count. This is
a cache of the last successful read, not an append-only archive of system history.

The archive is. `HistoryArchiveStore` keeps individual records past the seven
days Android retains, with the periods they cover, in a versioned file under
`noBackupFilesDir` that records its event layout. A file that exists but cannot
be read is never overwritten: saving pauses until the user deletes it. A write
that would pass the file limit drops the oldest records until it fits.
`HistoryArchiveRecorder` decides what is saved: the operations chosen in
settings, first copied from the history page's selection. The history page saves
what it reads; the recorder reads the rest when the app comes to the foreground,
at most every six hours. `HistoryArchiveMerger` puts saved records beside the
system's history. An interval fully covered by saved records keeps only its
rejections, and one partly covered keeps the accesses beyond the records inside
it, as `IntervalRecordSubtraction` computes; the repository applies the same
rule at the start of the system's own seven days.

App-list and history ViewModels share a locale-aware, 60-second application
metadata cache; explicit app-list refresh bypasses it.
