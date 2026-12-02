# Handoff — NextPlayer Sub AI Refactor

Updated: 2026-12-02
Active branch: `Chatgpt_dev` only. Never modify `main`.

## Product direction and scope

The external UI/feature set is considered sufficient for this phase. Do not add new UI scope unless the user explicitly requests it. Prioritize correctness, continuity, latency, persistence, and a testable APK.

## Target AI architecture

- SenseVoice is the local ASR engine.
- Groq is the primary translation provider.
- Native Gemini `generateContent` is the fallback provider.
- Player and Batch share `UnifiedSubtitleTranslator`.
- Word explanation uses the same Groq-first/Gemini-fallback provider path.
- ML Kit translation, OpenRouter request plumbing, Hugging Face integration, and legacy fallback endpoint are out of scope and should not be reintroduced.
- Qwen Uncensored 18+ was requested as a possible translation model. Verify model availability, provider support, and endpoint compatibility before claiming it works; do not hard-code an assumed model ID.
- Keep API keys local/on-device or in approved secret storage. Never commit or log keys.

## Required processing architecture: Single Process Pipeline

This is the central architectural requirement and is **not yet complete**.

One media URI must map to one application-scoped processing job and one authoritative cue/cache state. Player UI, Background Queue/Service, and SRT export must attach to and observe that same job. They must not create independent ASR/translation pipelines for the same media.

Required behavior:
1. A single coordinator/job registry owns processing by canonical media identity.
2. Opening the same video from Player or adding it to Batch attaches to the existing job; it must not reset cues or start duplicate ASR.
3. Leaving/detaching Player UI must not cancel the processing job.
4. Pausing playback must not pause AI processing.
5. Seeking must preserve completed cues/cache. Do not restart from zero; process missing/uncovered ranges without duplicate output or stale writes.
6. Translation must use a bounded queue with backpressure, ordered timestamps, and duplicate suppression.
7. Persist checkpoints/cues to durable app storage so the job can resume after process death or app relaunch. Do not rely on cacheDir for durable user work.
8. Background execution should use the appropriate Android foreground-work mechanism while active. A force-stop may terminate execution, but the next launch must recover from persisted state.
9. SRT export must be available during processing for completed cues and produce a complete final SRT when the job finishes. Prefer atomic file replacement.
10. Progress must distinguish decode/ASR, translation, and persistence rather than simply reflecting playback position.

A single shared translator class is not sufficient: the Player provider and Batch manager currently instantiate separate `SenseVoicePipeline` owners. The next major task is to unify job ownership and cue state in an application-scoped coordinator, then wire both clients to it.

## Recent implementation commits on Chatgpt_dev

- `a4200baf03e7afd34e4e88652ccd096dd091adb3` — added a Player-detached lifecycle hook to the AI subtitle provider contract.
- `469131554447ee07cc5c05dfdb411591f4b5c54a` — same-media attach no longer restarts processing; seek callback no longer restarts the entire current pipeline.
- `d5edcac8a558a5f6f285230aae3c9a9baf339515` — removed destructive pipeline cancellation when the Player overlay is disposed.
- `8615dbc94f3e0943eabfe19c5d89bde558c90726` — replaced the unbounded ASR cue channel with a bounded channel (capacity 12) and suspending send; filters punctuation-only ASR output while retaining alphanumeric/letter interjections.
- `f75bc9c3510bb4b9b2e93adf194326f3c9e3df0f` — Player overlay detach now calls the non-destructive lifecycle hook.

These changes reduce accidental restarts and unbounded buffering. They do not yet deliver the complete shared-job architecture or durable recovery.

## Previous AI/provider milestones

- `dbd9af1c5833ed293b4778b2da42e7250834284e` — unified translator, Gemini settings migration, shared word-explainer provider path and Player dialog integration.
- `995eb1ab348c20be48279b20f185c61b7eaef7c9` — fixed JSON cleanup helper and improved Gemini connection-test HTTP diagnostics.
- `7412d75743f7af8e031c9bbb9b7bd752d821b514` — added app/Player test gates and recorded full-suite test baseline.
- `df5bd6dc09355e3932a572d043eb1ce6e6ff9fbd` — split CI checks and excluded only the two known unrelated UI focus/layout test failures from the release gate.
- Gemini settings use `gemini_keys` / `gemini_model`. Existing `fallback_keys` / `fallback_model` are read only as migration input; saving migrates values and deletes old preference keys.
- Player and Batch use the same translator implementation, but their ASR pipeline/job ownership is still separate (see Single Process Pipeline above).

## Latest CI status

- Latest branch HEAD at this update: `f75bc9c3510bb4b9b2e93adf194326f3c9e3df0f`.
- GitHub Actions run #35: `46831703631`, workflow `Build Debug APK (personal)`.
- Run URL: https://github.com/nut2rqqs/nextplayers-sub/actions/runs/46831703631
- Last observed status: `pending`; conclusion is null and GitHub had not created any job records yet.
- Do not describe this run as passed or failed until GitHub reports a completed conclusion.
- Avoid pushing another commit while this run is pending because workflow concurrency cancels the previous in-progress run.

## Previous verified build baseline (not the latest source)

- Verified source/CI commit: `df5bd6dc09355e3932a572d043eb1ce6e6ff9fbd`.
- GitHub Actions run #30: `46796701661`, conclusion `success`.
- App unit tests: `:app:testDebugUnitTest` passed.
- Player unit tests: filtered release-gate suite passed. The filter excludes only the two known unrelated UI focus/layout failures below.
- Build: `:app:assembleDebug` passed.
- Artifact upload succeeded: `nextplayer-sub-debug-apk`, ID `15564267515`, size 169,399,709 bytes, SHA-256 `da4010639a0862715be798c0a9bf59303effce6579716496b087731dd5c5d5e7`, expires 2026-12-16.
- Actions page: https://github.com/nut2rqqs/nextplayers-sub/actions/runs/46796701661
- This artifact belongs to the older baseline commit, not the current HEAD with the latest lifecycle/queue changes.

## Known unrelated full-suite Player failures

A full Player test attempt in run #29 `46795758228` executed 203 tests: 201 passed and 2 existing UI focus/layout assertions failed:
1. `MoreOptionsViewTest.infoReplacesTheButtonsAndBackReturnsToThem` — expected the Share action to be focused after returning to the menu.
2. `ControlsTopViewTest.portraitMoreShowsOnlyActionsThatDidNotFitInTopBar` — portrait menu layout assertion at line 157.

These are outside the AI translation/word-explainer changes. They were not altered or hidden; the release gate explicitly runs every other Player test class.

## Runtime provider verification

- Settings action `บันทึก + ทดสอบการเชื่อมต่อ` makes real sample translation requests against every configured Groq key and native Gemini key, reporting provider/model, sample response and HTTP status on failure.
- CI cannot access API keys stored locally on the user's device, so successful live Groq/Gemini responses still require device-side testing with the user's own keys. Keys must never be committed or logged.
- Word explanation makes a real structured-generation request through the same provider chain.
- A successful HTTP key test alone is not proof that the intended model was actually invoked; verify the selected provider/model and response path.

## Verification checklist

- [x] Shared translator implementation used by Player and Batch.
- [x] Word explainer uses the shared provider chain.
- [x] ML Kit/OpenRouter/legacy fallback plumbing removed from the intended active path.
- [x] Non-destructive Player detach behavior implemented.
- [x] Same-media attach avoids restarting the current Player job.
- [x] Seek callback no longer blindly restarts the entire pipeline.
- [x] ASR cue channel is bounded and applies backpressure.
- [x] Punctuation-only ASR outputs are filtered.
- [ ] Latest run #35 passes unit tests and produces a fresh APK.
- [ ] Player and Batch use one application-scoped job coordinator and one pipeline per media identity.
- [ ] Seek recovery fills missing ranges while retaining completed cues and suppressing duplicates.
- [ ] Durable checkpoint/cache survives process death and app relaunch.
- [ ] Background processing lifecycle is verified, including pause and leaving Player.
- [ ] Partial and final SRT export are verified; writes are atomic.
- [ ] Live Groq and Gemini calls are verified with the user's own keys on device.
- [ ] Playback/translation and performance are tested on the user's POCO X7 Pro.

## Next engineering sequence

1. Let run #35 complete; inspect job logs and fix any actual failure before further code pushes.
2. Inspect the Player provider, Batch manager, pipeline, cache, service lifecycle, and all constructor call sites on the current branch.
3. Design and implement an application-scoped `SubtitleProcessingCoordinator` keyed by canonical media identity. Both Player and Batch must attach to the same job/state; avoid a superficial change that merely disables Batch.
4. Add coordinator tests for duplicate enqueue/attach, Player detach, pause, seek, cancellation, and job completion.
5. Implement seek-gap recovery and stale-result/duplicate suppression without discarding completed cues.
6. Move resumable job state to durable storage and implement atomic partial/final SRT export.
7. Run focused unit tests, Player test gate, and debug APK build. Publish only an artifact tied to the exact verified HEAD.
8. Ask the user to install and test on POCO X7 Pro for real API latency, translation quality, pause/background behavior, seek recovery, and SRT output.

## Constraints

- Only `Chatgpt_dev`; never touch `main`.
- Preserve unrelated work; inspect current branch state before editing.
- No paid provisioning or spending without explicit advance approval.
- Never claim a provider call, test, build, device test, or artifact is verified without evidence.
