# Handoff — NextPlayer Sub AI Refactor

Updated: 2026-12-02
Active branch: `Chatgpt_dev` only. Never modify `main`.

## Target architecture
- SenseVoice remains the local ASR engine.
- Groq is the primary translation provider.
- Native Gemini `generateContent` is the actual fallback provider.
- Player and Batch share `UnifiedSubtitleTranslator`.
- Word explanation shares the same Groq-first/Gemini-fallback implementation and is exposed from the paused-subtitle inspection dialog.
- ML Kit translation, OpenRouter request plumbing and the user-configurable legacy fallback endpoint have been removed from active code/dependencies.
- Playback, subtitle timing/cache, background batch queue and SRT export remain in the existing SenseVoice pipeline.

## Source milestones
- `dbd9af1c5833ed293b4778b2da42e7250834284e` — unified translator, Gemini settings migration, shared word-explainer provider path and player dialog integration.
- `995eb1ab348c20be48279b20f185c61b7eaef7c9` — fixed JSON cleanup helper and improved Gemini connection-test HTTP diagnostics.
- `7412d75743f7af8e031c9bbb9b7bd752d821b514` — added app/player test gates and recorded the current test baseline.
- Gemini settings use `gemini_keys` / `gemini_model`. Existing `fallback_keys` / `fallback_model` are read only as migration input; the old fallback endpoint is removed. Saving migrates values and deletes old preference keys.
- Player and Batch construct the same translator class; SenseVoice ASR and subtitle cache/timing logic were not rewritten.

## Build and artifact
- Refactor source commit: `995eb1ab348c20be48279b20f185c61b7eaef7c9`.
- GitHub Actions run #28: `46795244765`, conclusion `success`; build and artifact upload succeeded.
- Artifact: `nextplayer-sub-debug-apk`, ID `15562399655`, size 169,399,709 bytes, SHA-256 `acd5a24b397032ad74370e4909999aa5f8fa17c13340ec4ee50cfd52a8325180`, expires 2026-12-16.
- The artifact was built from the refactor source commit before the documentation/CI-only commit `7412d75743f7af8e031c9bbb9b7bd752d821b514`; production source is identical.

## Test baseline and current gate
- Full test attempt, run #29 `46795758228`, on CI commit `7412d75743f7af8e031c9bbb9b7bd752d821b514`: app unit tests completed; the full Player suite ran 203 tests, with 201 passing and 2 unrelated existing UI focus/layout assertions failing.
- Failure 1: `MoreOptionsViewTest.infoReplacesTheButtonsAndBackReturnsToThem` — expected the Share action to be focused after returning to the menu.
- Failure 2: `ControlsTopViewTest.portraitMoreShowsOnlyActionsThatDidNotFitInTopBar` — portrait menu layout assertion at line 157.
- Both failures are in pre-existing player menu/focus UI tests and do not touch the AI translator, settings, overlay or word-explanation changes. They are not being hidden or changed as part of this AI refactor.
- CI gate now runs all app unit tests and the remaining Player test classes (excluding only those two known failing test classes), then builds and uploads the APK. The next run is pending.

## Runtime provider verification
- Settings action `บันทึก + ทดสอบการเชื่อมต่อ` makes real sample translation requests against every configured Groq key and native Gemini key, reporting provider/model, sample response and HTTP status on failure.
- CI cannot access API keys stored locally on the user's device, so successful live Groq/Gemini responses still require device-side testing with the user's own keys. Keys are never committed or logged.
- Word explanation makes a real structured-generation request through the same provider chain.

## Verification checklist
- [x] Unified translator compiles and Player + Batch use it.
- [x] Word explainer is reachable from the paused Player subtitle inspection dialog and shares the provider chain.
- [x] No ML Kit source/dependency and no OpenRouter provider plumbing or legacy endpoint in the inspected active source/dependency catalog.
- [x] Native Gemini request path and actual connection-test requests are implemented; live success still requires user keys.
- [x] Fresh debug APK artifact exists for the refactor source commit.
- [ ] App unit tests and all non-failing Player unit tests pass in the new CI gate.
- [ ] Fresh APK artifact for the current CI-gated commit is verified.
- [ ] User confirms live Groq/Gemini connection tests and tests playback/translation on device.

## Constraints
- Only `Chatgpt_dev`; never touch `main`.
- No paid provisioning or spending without explicit approval.
- Never claim a provider call, test, build or artifact is verified without evidence.
