# Handoff — NextPlayer Sub AI Refactor

Updated: 2026-12-02
Active branch: `Chatgpt_dev` only. Never modify `main`.

## Target architecture
- SenseVoice remains the local ASR engine.
- Groq is the primary translation provider.
- Native Gemini `generateContent` is the actual fallback provider.
- Player and Batch share `UnifiedSubtitleTranslator`.
- Word explanation shares the same Groq-first/Gemini-fallback implementation and is exposed from the paused-subtitle inspection dialog.
- ML Kit translation, OpenRouter request plumbing and user-configurable fallback endpoint have been removed from active code/dependencies.
- Playback, subtitle timing/cache, background batch queue and SRT export remain in the existing SenseVoice pipeline.

## Source milestones
- `dbd9af1c5833ed293b4778b2da42e7250834284e` — unified translator, Gemini settings migration, shared word-explainer provider path and player dialog integration.
- `995eb1ab348c20be48279b20f185c61b7eaef7c9` — fixed JSON cleanup helper and improved Gemini connection-test HTTP diagnostics.
- Gemini settings now use `gemini_keys` / `gemini_model`. Existing `fallback_keys` / `fallback_model` values are read as migration input; legacy fallback endpoint is removed. Saving migrates values and deletes the old preference keys.
- Player and Batch now construct the same translator class; SenseVoice ASR and subtitle cache/timing logic were not rewritten.

## Verified build
- Branch head at build: `995eb1ab348c20be48279b20f185c61b7eaef7c9`.
- GitHub Actions run #28: `46795244765`, conclusion `success`.
- `Build debug APK` and `Upload artifact` steps both succeeded.
- Artifact: `nextplayer-sub-debug-apk`, ID `15562399655`, size 169,399,709 bytes, SHA-256 `acd5a24b397032ad74370e4909999aa5f8fa17c13340ec4ee50cfd52a8325180`, expires 2026-12-16.
- This proves the refactor compiles and a fresh debug APK was packaged. Unit-test tasks are being added to the workflow in the next commit; their result is not yet verified.

## Runtime provider verification
- The Settings button `บันทึก + ทดสอบการเชื่อมต่อ` performs real sample translation requests against every configured Groq key and native Gemini key and displays each provider's model, success/failure and sample response/HTTP status.
- The repository/CI cannot access API keys stored locally on the user's device, so successful live Groq/Gemini responses remain pending a device-side test with the user's own keys. Keys are not committed or logged.
- The word-explainer dialog issues a real structured generation request through the same provider chain.

## Verification checklist
- [x] Unified translator compiles and Player + Batch use it.
- [x] Word explainer is reachable from the paused Player subtitle inspection dialog and shares the provider chain.
- [x] No ML Kit source/dependency and no OpenRouter provider plumbing or legacy endpoint in the inspected active source/dependency catalog.
- [x] Native Gemini request path and actual connection-test requests are implemented; live success still requires user keys.
- [x] GitHub Actions debug build succeeds for the refactor commit.
- [x] Fresh debug APK artifact exists for the refactor commit.
- [ ] App and Player unit-test tasks pass in CI.
- [ ] User confirms live Groq/Gemini connection tests and tests playback/translation on device.

## Next verification
- Workflow now runs `:app:testDebugUnitTest` and `:feature:player:testDebugUnitTest` before `:app:assembleDebug`.
- Verify the next CI run, fix any test/build regressions, and record its artifact and test result here.

## Constraints
- Only `Chatgpt_dev`; never touch `main`.
- No paid provisioning or spending without explicit approval.
- Never claim a provider call, test, build or artifact is verified without evidence.
