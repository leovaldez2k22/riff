# Music session store — Step 15 / R2.2

13 November 2026. D7's accepted WebView2 route is the source of the credential shape. Owner chose to retain the old OAuth implementation disabled and permitted future account-write features with fake-only tests (D8); real account operations remain held. The owner separately approved the pinned Microsoft WebView2 SDK integration on 13 November. This step does not claim Google/WebView compatibility or signed-in media acceptance.

AccountSessionCoordinator exposes credential-free SignedOut/Restoring/SignedIn/Expired state beside token. A Music session contains bounded cookies/visitor/data-sync ID/account selector/revision, has a redacted value string and is sealed through the existing DPAPI vault under a separate Music credential directory. An encrypted active pointer retains scope/profile; restore checks the same stable identity before publication. Raw Music identity never adopts an old OAuth channel scope or uses chooser position. Stored profiles omit email. Isolated account-menu verification follows Android's accepted-header/401 versus unverified distinction, with no ambient account client/redirects and bounded time/body.

Restoring corrupt, refused or unverified credentials retains the known account scope and local data, shows Expired/reconnect and exposes no provider credential lease. Sign-out/cancel invalidate pending verification; sign-out clears the session and active pointer while preserving local data. A sealed logout intent survives interrupted cleanup, preventing automatic restoration and allowing retry. The browser cleanup callback is injected for Step 16, rather than pretending a vault deletion clears a browser profile. Cookie sessions have no OAuth refresh grant: the refresh seam rechecks retained sealed credentials once and never opens a browser silently. Worker delivery remains Step 19.

## Verification

Compilation passed. The first focused invocation had one JUnit initialization failure (a Kotlin expression-bodied test returned an exception instead of void); 19 existing regression tests passed. Test functions now declare Unit; AccountSessionTest passed alone, eight cases before the additional interrupted-logout test. Final focused checks pass **5 suites / 28 tests, zero failures/errors/skips**, including the added interrupted-logout case (`artifacts/desktop/r2-2-focused-final.json`, `r2-2-focused-final.log`). The full desktop lane is **PASS_LOCAL: 168 suites / 875 tests, zero failures/errors/skips**, compile/provider-jvm PASS (`artifacts/quality/lanes/r2-2-desktop/lane-summary.json`, `desktop-unit.json`, `artifacts/desktop/r2-2-lane.log`). No known flake was rerun/accepted. Tests use fake probes/markers and temporary current-user DPAPI files, and check restart, file removal, stale verification/cancel, corruption with guest sentinel retained, refusal/unverified owner retention, failed seal, disabled OAuth, public profile parsing and log/diagnostic exclusion.

## Source/parity scope

The brief says to update AccountSession.kt and AccountProfile.kt rows, not close mixed files prematurely. Both rows name the implemented store/profile portions and the concrete remaining browser/worker or playback-metadata integration in Steps 16–19. No parity count is falsely reduced. Source watches identify the actual source revisions read.

## Owner holds

Real sign-in/restart/sign-out, browser data cleanup and provider compatibility require the owner's later screen/account session. No new library/artifact, app window, speaker output or real-account write is part of this store change. The approved WebView2 integration remains Step 16.

## Completion

README rule 9 is complete: PLAN 9.2/recovery R2.2, public capability and owner-decision ADR, mixed-file parity scope, source watches, privacy and unfinished acceptance are updated. Committed locally as `Desktop: Music session store (PLAN 9.2, recovery R2.2)`; Git supplies the hash. No real account, browser window, speaker output or account write was used. The separately approved WebView2 SDK was verified during preparation for Step 16, not used by store tests.
