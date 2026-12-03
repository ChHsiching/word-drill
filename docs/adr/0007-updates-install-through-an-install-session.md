# ADR 0007: The app installs its updates through an install session, and the system does not ask once the install permission was granted

## Status

Accepted (owner decision of 2026-12-01). Amended 2026-12-03: HyperOS refuses the silent session, so Xiaomi commits with the user's confirmation.

## Context

0.3.0 and 0.3.1 handed the downloaded APK to the system installer through a view intent. Two defects kept that path from ever reaching the installer, see the fix commit on `fix/v0.3.2-update-install`. Working as designed, the path still would have shown the system's confirmation on every update, after the one-time visit to the install-unknown-apps page.

Android 12 added `PackageInstaller.SessionParams.setRequireUserAction(USER_ACTION_NOT_REQUIRED)`. An app that updates itself, holds the install permission and declares `UPDATE_PACKAGES_WITHOUT_USER_ACTION` can commit an install session that the system carries out without a confirmation.

## Decision

- After the download the installer writes the APK into a `PackageInstaller` session and commits it with `USER_ACTION_NOT_REQUIRED`.
- A session that needs the user, `STATUS_PENDING_USER_ACTION`, arrives when the install permission is missing. The app opens the intent the system sends with it.
- The app explains the install permission in a dialog before it opens the system's page for the first time.
- The download stays with the system's DownloadManager. The app shows its progress in the update dialog until the system's page opens or the app closes.
- The app no longer uses a file provider for the 12-and-later path. The session reads the downloaded file directly; the provider stays for the 8 to 11 page.
- The lowest supported Android version is 8.0 (API 26), the floor the update permission itself sets. The owner chose compatibility: Google's own distribution data put Android 11 and older at 22.2 percent of active Play devices (October 2026 snapshot), a share too large to shut out of every feature. Research notes in .scratch/research-android-version-share-and-hot-update.md.
- Two install paths, by version. Android 12 and later: the session with `USER_ACTION_NOT_REQUIRED`. Android 8 to 11: the completed download opens the system's own installer page through the file provider, the standard mechanism of those versions, and the dialog closes as the page opens. The session's pending-user callback was the first choice for 8 to 11, but the available Android 11 emulator never processed a committed session of any installer, so that path cannot be validated there and the proven view intent carries those versions instead.
- The build keeps the dex files compressed. From that floor the build tools store them uncompressed, and the package a user downloads doubles.

## Consequences

- The first update of an install goes through the system's install-unknown-apps page once. Manufacturer installers may still add a confirmation of their own.
- When the system installs silently, the app closes and the user opens it again. Android does not let an app reopen itself after it was replaced.
- 0.3.0 and 0.3.1 never reached the installer, so users on those versions install 0.4.0 by hand. The in-app update works from 0.4.0 on.

## Considered options

- Keep the view intent. It needs the confirmation every time, and it depends on a completion broadcast that Android 14 and later drop for a receiver registered not exported.
- Download inside the app instead of the DownloadManager. This loses the system's retries and its notification, and the update dialog can show the DownloadManager's progress either way.

## Amendment 2026-12-03: Xiaomi commits with the user's confirmation

The first real update on the owner's phone (Redmi K90 Pro Max, HyperOS 4.0.6, Android 17) downloaded in full and then failed: the dialog closed and the Me tab showed 安装失败，可重新检查更新. The system log names the cause:

```
E PKMSImpl: MIUILOG- assertCallerAndPackage: uid=10552, installerPkg=com.github.chsiching.worddrill, packageName: com.github.chsiching.worddrill, msg=Permission denied
D PackageInstallerSession: Marking session 1822183592 as failed: INSTALL_FAILED_ABORTED: Permission denied
```

HyperOS adds a caller check of its own and fails a session committed with `USER_ACTION_NOT_REQUIRED` by an installer it has not allowlisted, before the package is installed. The check is not about the install permission: it was granted. MIUI has broken the PackageInstaller silent-update path for years (the same log line in vvb2060/PackageInstallerTest and in PKForge issue 25), and the session that asks the user works there.

Decision: on devices whose manufacturer is Xiaomi, the session is committed with the default `USER_ACTION_REQUIRED`. The system then sends `STATUS_PENDING_USER_ACTION` with its confirmation page, which the receiver already opens; the update dialog closes as the page opens, and the user confirms the install there once per update. Stock Android and other manufacturers keep the silent path, which needs no confirmation. The install permission still applies to both.

Consequences: on Xiaomi the update costs one more tap in the system's install page. The failure no longer appears without a reason: the receiver logs the status and message, and a confirmation page that cannot open ends in the failure notice instead of a crash.

The same test found a second defect behind the first. The receiver read the page from `android.content.pm.extra.INTENT`, a key the session never fills; the page travels in `Intent.EXTRA_INTENT` (`android.intent.extra.INTENT`, the extra in the delivered broadcast). The page therefore read as null and the dialog sat at 正在安装 while the session waited. The receiver now reads `Intent.EXTRA_INTENT`, reports a pending action without a page as a failure instead of waiting, and an instrumented test sends the broadcast as the system sends it.

The owner also asked why the progress dialog said 正在更新 over 正在安装 and repeated the state in a fact row. The dialog now names one phase per state: 正在下载 with the share (45%) and the bar, then 正在安装 with the one line that matters (应用会关闭，重新打开就是新版本).
