# ADR 0006: Releases are APKs on GitHub Releases, signed with one permanent key

## Status

Accepted (spec of 2026-11-18; first release under the key on 2026-11-30)

## Context

Until v0.2.1 the release workflow built debug APKs with the runner's temporary key, so every release had a different signature and Android refused to install one over the other. A user had to export, uninstall, install and import for every update. The in-app update needs one signature that never changes.

## Decision

- A release is an APK asset on the app's GitHub Releases page. The app compares its version with the newest release on launch and on demand, downloads the asset, and installs it through an install session (ADR 0007).
- Every release from v0.3.0 on is signed with one dedicated key. Android installs an update in place only over the same signature, so the key cannot change as long as an install made from it is in use.
- The key and its passwords stay outside the repository, in the owner's folder for vital files and in the repository's Actions secrets. They never enter a commit, a report or a conversation.
- No app store and no update server. The spec scoped distribution to GitHub Releases.

## Consequences

- The update check calls GitHub's API without an account, and GitHub allows one IP address sixty such calls per hour. When the quota is used up, the check reads the latest-release address instead and gets the version number without the release notes (v0.3.1).
- Installs made from v0.2.0 or v0.2.1 carry a different signature and cannot update in place. v0.3.0 was a destructive update, and its release notes lead with export, uninstall, install and import.
- The in-app update of 0.3.0 and 0.3.1 never reached the installer (ADR 0007). Users on those versions install 0.4.0 by hand.
- Losing the key ends in-place updates for every user. The owner keeps it with vital documents.
