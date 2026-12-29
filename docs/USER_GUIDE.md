# AppOpsNext user guide

**English** | [简体中文](USER_GUIDE.zh-CN.md) | [繁體中文](USER_GUIDE.zh-TW.md) | [Русский](USER_GUIDE.ru.md)

For requirements and installation, see the [README](../README.md).

## Apps and permissions

### App list

Browse apps, search names and packages, sort by name, install time, or update
time, and choose whether to show system apps. On a device with several users,
switch to another user such as a work profile or private space.

Show only the apps that AppOpsNext changed, with the latest change first.
Switch to By permission to see the mode of every app for one operation and
change it there.

### View and change AppOps

Inspect package and UID modes, search operations by localized or system name,
and verify changes by reading them back. A permission that still has the mode
AppOpsNext set shows Changed by AppOpsNext. After something else changes the
setting, restore the previous setting or keep the current one.

On MIUI and HyperOS, the list includes the private operations that the device
reports. The operations that the security center asks about can use the Ask
mode.

### In-app notifications

See the permissions whose current setting is different from the one AppOpsNext
last set. Restore one item or all items, or keep the current setting. The page
also shows new app rule results, Setting guard events and new versions.

AppOpsNext compares the settings when it opens, when it returns to the
foreground and when the records change. It does not compare while it is closed.

### Allow an operation temporarily

When changing a single operation to **Allow**, select **Allow temporarily** in
the confirmation. If the app is not already open, open it within 2 minutes.
AppOpsNext restores the previous mode about 15 seconds after it detects that
the app has left the screen or the screen is locked. Returning during that
interval keeps the allowance active. The mode is also restored if the app is
not opened in time.

The app details show the temporary allowance and the mode it will return to.
Select **Revoke now** to end it early. The notification names the app and
operation and opens the app details. Temporary allowances work with Setting
guard turned off.

### Block sensor access

Enabling **Block sensor access** in app details causes Android's SensorService
to treat the target app as idle, even when it is running in the foreground.
This can reduce unwanted redirects from shake-triggered ads, but does not hide
ads and may affect sensor-dependent features such as games and step tracking.

This feature is only available for non-system apps with an exclusive UID under
the primary Android user. Availability depends on the device.

The setting is stored locally. After a reboot, sensor blocking resumes once
AppOpsNext regains privileged access. Until then, the app may still receive
sensor data. Blocking is not automatically restored after an app is
reinstalled.

Disabling the switch restores Android's normal sensor access policy. If any
restrictions remain after an app is uninstalled, a device reboot is required to
clear them.

## What an AppOps change means

**AppOps and Android runtime permissions are separate layers.** Setting an
AppOp to Allow cannot grant a missing runtime permission. Android or an OEM
policy may also normalize or reject a requested mode. AppOpsNext explains
runtime-permission failures and provides a route to the app's system settings.

Some Android 16 devices restrict AppOps changes for runtime permissions such as
camera, microphone and location. When these restrictions apply, AppOpsNext uses
the compatibility revocation flag (REVOKED_COMPAT) to enforce Ignore. This keeps
the app's granted permission and does not stop its process. The system permission
settings can still show the permission as allowed. On these devices, Deny is not
available for the affected permissions. If you select Deny, AppOpsNext uses Ignore.

Each change is verified after it is written. If it fails, AppOpsNext tries to
restore the original setting and shows the result. The [architecture
notes](ARCHITECTURE.md#safe-write-proof) describe the steps.

**System default** clears the stored mode. Versions up to 1.8.1 left a "System
default" record instead, which can block operations such as reading the
clipboard or running in the background. The app details point out these records.
Select **Allow** to clear one.

If no other app shares the UID, **System default** also clears a UID-level
**Ignore** or **Deny**. A UID-level **Allow** stays. If several apps share the
UID, such a restriction is not cleared automatically and the change is reported
as failed.

Some operations are controlled by another one. For example, `WIFI_SCAN` follows
approximate location. They have no setting of their own, so AppOpsNext shows the
mode of the controlling operation. Changing one changes that operation and
everything else it controls, which the confirmation points out.

On Android 16, approximate location cannot be restricted on its own while
precise location is available. Setting approximate location to **Ignore** or
**Deny** also restricts precise location, which the confirmation points out.
Restore the two separately. A template rule that allows precise location is
kept, and the restriction of approximate location then fails. Templates applied
automatically to new apps do not add this change.

UID-scoped changes can affect multiple apps sharing that UID. The confirmation
screen identifies those packages. Automatic scope fallback is constrained to
avoid silently extending a change to other apps. Batch results report each
target separately.

## Templates and newly installed apps

### Templates and batches

Use **Templates** for reusable rules. Create and reorder them, apply a template
to multiple apps, or change several operations in one app.

Multi-select lists offer Select all for the items shown. Batch confirmations
list the target mode and the items to change. After a batch finishes, run its
failed changes again. When Setting guard is on, a template batch can also guard
the settings it applied.

### Newly installed apps

Automatic template application for newly installed apps is optional. Configure
its rules before enabling it, and inspect the saved per-rule results
afterwards. The first reconciliation establishes an existing-app baseline. It
does not retroactively apply the template to every installed app.

Permissions an app does not have yet cannot be restricted in advance. A rule
that sets Ignore or Deny for one is marked **Not granted** in the results. Once
the permission is granted, the restriction ends and the template has to be
applied again.

- **Apply right after install:** a process kept in Shizuku or root watches for
  installs, so the template applies without opening AppOpsNext. It needs
  Shizuku or root to be available, and its process starts again when Shizuku
  restarts or the device reboots in root mode. A periodic background check
  handles anything missed.
- **Restore settings after reinstall:** AppOpsNext keeps the change records of
  a removed app for 30 days and restores its settings when the app is installed
  again.

## History

Use **History** to review system records. Explore permission distribution, app
statistics, and timelines by day range and app, including counts of denied
attempts, and choose and reorder the operations you follow. A daily heatmap
shows how accesses spread over the weeks.

### How history works

History comes from records retained by Android. AppOpsNext prefers individual
access records and falls back to time-bucketed system statistics where needed,
such as for clipboard access. Retention and timestamp precision depend on the
device; this is not a complete, independently recorded audit log. Denied attempts
are shown as interval counts alongside accesses, including when individual access
records exist. Interval boundaries are labelled; they are not individual rejection
timestamps. Aggregate accesses are not counted again when discrete records are
available. The seven-day chart continues to count accesses only.

- Each operation's last successful result is saved locally and restored when
  the app reopens, with its update time shown on the page.
- Returning within **five minutes** reuses fresh results. Older or missing
  results are read when the history screen is visible, the app is in the
  foreground, and the backend is connected; periodic refresh follows the same conditions.
- Manual refresh bypasses the freshness check. Results update as each operation
  finishes, and a failed read keeps the previous result with an error message.
- Before the first successful read, the page distinguishes unloaded history
  from a genuine zero count.

The saved result is a cache of the latest successful read. It is stored in the
app's private storage and excluded from Android backup; clearing app data or
uninstalling removes it.

### History persistence

Android keeps individual records for seven days; older accesses survive only as
interval counts without their times. With **Settings → History persistence**
turned on, AppOpsNext keeps the individual records of the permissions chosen
there (camera, microphone, and precise and approximate location, the ones with
individual records):

- The choice starts from the history page's selection and is independent of it
  afterwards.
- Permissions the history page shows are saved as it refreshes. The rest are
  saved when the app is opened, at most every six hours. When reads and writes
  succeed, opening the app at least once every seven days avoids gaps caused
  by individual records expiring.
- Periods that were not saved are filled from interval counts within 30 days.
  An interval that partly overlaps saved records counts only the accesses
  beyond them, which can be slightly high because Android may merge accesses
  into one record.
- Up to 100,000 records are kept, oldest removed first. They stay on the device,
  are excluded from backup, can be exported as CSV, and can be deleted by date
  range or all at once.
- A saved file that cannot be read, for example after a downgrade, is left as
  it is and saving pauses until it is deleted, rather than being overwritten.

Denied attempts are never saved as individual records by Android. To record
them one by one, use the experimental access monitor and its log.

## Advanced features

Access monitoring, permission change listeners, and Setting guard are
experimental.

### Access monitoring

Watch chosen operations for chosen apps, with per-point reporting intervals,
outcome filters and off-screen-only reporting. Notification permission is
required for alerts. A registry check reports confirmed or unconfirmed
coverage. A monitor log keeps every reported access, allowed or refused,
whatever the notification settings.

A monitor template holds a set of permissions with their monitor settings, and
you can apply it to several apps at one time. On MIUI and HyperOS, the monitor
can try to watch the private permissions of the system, which is not verified.

### Permission change listeners

Inspect a snapshot of processes registered for permission mode changes.

### Setting guard

Get a notification when the system, a vendor policy, or another app changes a
guarded setting, and optionally restore it. Setting guard checks guarded
settings hourly or in real time.

Each rule can restore its target mode automatically, after an optional delay or
after you leave the app. Each rule has a limit on restore attempts in 24 hours,
3 by default, which you can change.

### Stop background work

Stop background work turns off the access monitor and stops the install watcher
in one step.

## Settings and maintenance

### Settings and diagnostics

Switch between English, Simplified Chinese, Traditional Chinese, Russian, or
the system language. Choose a theme: follow system, light, or dark. Inspect
connection status and diagnostic reports. When a newer release is available, a
yellow dot appears next to the version on About AppOpsNext.

### Backup and migration

Export templates, preferences, the access monitor selection, your own monitor
templates, and Setting guard rules to a file. An import shows a preview of the
changes and applies them only after you confirm.

### Root mode

The app restarts when **Working mode** changes in **Settings → Connection**. In
root mode, AppOpsNext starts after a reboot by itself, and the features that
were turned on resume once root is granted again. Root mode has not yet been
tested on a rooted device.

### Update the app

Open the new version from the in-app notifications or from About, then download
and install it there. The app checks the APK against the SHA-256 published on
GitHub and against its own signing certificate, then installs it through
Shizuku or root and reopens. When neither is available or the install fails,
the system installer opens instead.

Installing the release APK over the existing app by hand works too. Both keep
the settings.

### After a reboot

If Shizuku stops after a reboot or authorization is revoked, restore the
connection before making new privileged reads or changes. Saved history remains
viewable without that connection.

While its switch is on, the access monitor resumes when AppOpsNext is opened
after Shizuku is running and connected. In root mode it tries to resume by
itself after a reboot. If the system refuses a start from the background, open
AppOpsNext once.

## Troubleshooting

- **Cannot connect:** confirm Shizuku is running and AppOpsNext is authorized,
  or in root mode that the root manager allows AppOpsNext, then check
  **Settings → Connection**. The app tries its bundled native backend first and
  a fallback service if native startup fails.
- **A mode will not apply:** check the Android runtime permission and the
  reported verification result. Some system restrictions cannot be overridden
  through AppOps. On some Android 16 devices, you can set runtime permissions only
  to Ignore. See [What an AppOps change means](#what-an-appops-change-means).
- **History looks old or incomplete:** check the saved update time, refresh
  manually, and verify the connection. Android controls which records exist.
- **The access monitor reports nothing:** it is experimental and depends
  on a privileged interface that not every ROM provides. Turn it on again and
  read the registry check result; it can be confirmed, unconfirmed or failed,
  and partial registration and callback parsing errors stay visible. Matching
  registrations do not prove callback delivery. Enable notification permission
  and the monitoring notification channels. Also confirm at least one app and operation are
  selected, since nothing is watched by default.
- **Monitor counts differ from app calls:** the count represents reported
  events, which Android may emit more than once for one call. A monitoring
  point may also carry a reporting interval, in which case anything inside that
  interval is not reported at all. Only the selected apps in the current user
  profile are included. The monitor is not an exact API-call audit log.
- **A busy permission fills the notification:** an operation such as location is
  reported once per delivered fix, so watching one without an interval produces
  a report per second. Give that monitoring point a reporting interval in
  Settings, Advanced features, Monitor settings, Monitoring points.
- **"Only when off screen" still reports what you can see:** the monitor reads
  the process state AppOps keeps for the app, and treats anything other than
  the app being on screen as off screen — including a foreground service. If
  the state cannot be read at all, the access is reported rather than dropped,
  so a monitor that cannot check something never goes quiet.
- **The monitor stops after a force stop:** a force stop removes its service
  and prevents Android from restarting it. Opening AppOpsNext again brings it
  back while the switch is still on.
- **The monitor stops after the screen has been off for a while:** some vendors'
  battery optimisation or background management ends the app's process, and a
  foreground service does not survive it either. To run the monitor for long periods, exclude AppOpsNext from battery
  optimisation in system settings and lock it in the recents list. Opening the
  app again restores the monitor.
- **Some permissions are not monitored:** the monitor leaves out a selected
  permission that the device does not recognize and lists it in Advanced
  features. The other permissions are still monitored.
- **Reporting a problem:** include the device, Android/ROM version, reproduction
  steps, and a diagnostic report from Settings. Review and redact that report
  before posting it in a public issue.
