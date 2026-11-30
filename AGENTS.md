# Instructions for coding agents

## Project and build

- This repository contains Kotlin ReVanced patches. Preserve the existing patch DSL, package layout, and local utility conventions.
- Build the patch bundle with `./gradlew clean :patches:buildAndroid --no-daemon`.
- A successful Gradle build proves the patch bundle compiles; it does **not** prove that a patch matches or works in a Telegram APK. Runtime patching must be verified against the target APK before claiming success.

## Telegram version matching

- Use the official Android source at [DrKLO/Telegram](https://github.com/DrKLO/Telegram) to understand intended behavior.
- Before relying on a source checkout, verify its version in the root `gradle.properties` (`APP_VERSION_NAME`). At the time this file was added, upstream `master` reported `13.2.1`.
- Use source code to understand the logical operation, but use the exact target APK's DEX as the authority for R8-obfuscated class names, method names, descriptors, registers, and control flow.
- Do not infer DEX register assignments from source locals, and do not assume a neighboring instruction is the intended value. Inspect try/catch paths and merge points.
- The extracted APK used for the Telegram 13.2.1 investigation is in [who0ps/temp](https://github.com/who0ps/temp), under `base/classes*.dex`.

## Telegram 13.2.1 findings

- **Bypass Integrity:** upstream source calls `AndroidUtilities.getCertificateSHA256Fingerprint()` from `ConnectionsManager`. The helper obtains the signing certificate, parses it as X.509, hashes its encoded bytes with SHA-256, and converts the digest to hex. In the inspected release DEX this helper is inlined into `ConnectionsManager.<init>(I)V`. The hex result is copied to a shared local after a try/catch merge; the catch path writes the empty-string fallback to that same local. Do not derive the target register from the catch-all handler's instruction shape (its exact opcode, e.g. `MOVE_OBJECT` vs `CONST_STRING`, and its address relative to the DEX try table, have both varied across builds and caused repeated breakage through v1.0.8). Instead, derive the register purely from the normal path: starting at the `Utilities` byte-array-to-string call, walk forward tracking the last register written (handles both a direct `MOVE_RESULT_OBJECT` target and a later rename into the shared local) and stop at the unconditional branch that jumps past the catch-all fallback assignment to the merge point before `TimeZone.getDefault()`. Since both control-flow paths must write the same local for the merge to verify, this is sufficient without ever inspecting the catch handler or the try table.
- **Disable Auto Update:** the source update gate is in `LaunchActivity.onResume()`, where `SharedConfig.pendingAppUpdate` and `can_not_skip` control the blocking update screen. Suppress the pending update at that gate; do not return early from the whole `onResume()`.
- **Download Speed Boost:** the inspected DEX maps the file operation parameter update to `org.telegram.messenger.g7.t()V`. Its chunk-size/concurrency fields are obfuscated, so verify field descriptors and story/preload behavior against DEX before changing values.
- **Hide sponsored ads:** locate the relevant controller method using its `TL_messages_getSponsoredMessages` request reference rather than assuming the source method name survives R8.

These are version-specific observations. Re-inspect source and DEX when the Telegram version changes.

## Telegram 13.4.0 findings

- The `org.telegram.messenger` 13.4.0 (73711) DEX files are in [who0ps/temp](https://github.com/who0ps/temp), under `org.telegram.messenger/classes*.dex`. At that time DrKLO/Telegram reported `13.3.1`.
- R8 names changed completely compared with 13.2.1. Do not hardcode obfuscated class, method, or field names; match by stable data (framework/TL references, literals) and require exactly one match.
- **Download Speed Boost:** `FileLoadOperation.updateParams()` is `i44.r()V`; it was `g7.t()V` in 13.2.1. It is the only method with the literals `0x80000`, `0x20000`, and `0x7d000000` together. The two request-count fields are now `byte`. The patch does not rewrite the method: it jumps from the first conditional to Telegram's own 512 KiB branch, keeping the story override and `maxCdnParts` computation. The jump target requires the registers set before the first conditional to remain valid; re-check this in the DEX on a new version.
- **Hide comments button:** `MessageObject.isLinkedToChat(long)` is `bw6.B3(J)Z` (outside `org/telegram/messenger/`), with its three calls in `q72.y3`. `TLRPC$Message.replies` and `TLRPC$MessageReplies.channel_id` keep their names; do not filter by the owner's package.
- **Hide sponsored ads:** `MessagesController.getSponsoredMessages(long)` is `e47.N1(J)Lb47;`, with callers `tq1.ab` and `tq1.z4`. The only other method creating `TL_messages_getSponsoredMessages` is `VideoAds.load()V`, handled by the video ads patch. Returning `null` matches the upstream "no ads" path.
- DEX files can be analysed with `androguard` (`pip install androguard`).

## Release hygiene

- A push to `main` runs the release workflow; a `fix:` commit publishes a new release.
- The release configuration uses a glob over `patches/build/libs/patches-*.rvp`. The release workflow first builds the current Gradle version for validation, then semantic-release bumps the Gradle version and builds the next version during its prepare/publish phase. Without cleanup between those phases, both versioned `.rvp` files are uploaded.
- Remove stale `.rvp` outputs before the validation build, and fail unless exactly one validation `.rvp` is present. Then remove that validation artifact again immediately before semantic-release; its publish step should leave only the package matching the new tag.
- In the ReVanced Manager bundle JSON, select `patches-${TAG#v}.rvp` by exact name. Never select the first asset whose name ends in `.rvp`.
- After publishing, verify the release contains exactly one `.rvp`, that its name matches the tag, and that `patches-bundle.json` points to it. Check the uploaded asset's SHA-256 when reporting the build.
