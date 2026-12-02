# Handoff — NextPlayer Sub AI Refactor

Updated: 2026-12-02
Active branch: `Chatgpt_dev` only. Never modify `main`.

## Target architecture
- SenseVoice remains the local ASR engine.
- Groq is the primary translation provider.
- Native Gemini `generateContent` is the real fallback provider.
- Player and Batch share one translator implementation.
- Word explanation uses the same provider chain and key/model settings.
- No ML Kit translation, OpenRouter, or user-configurable legacy fallback endpoint.
- Preserve playback, cue timing, subtitle cache, background batch queue and SRT export.

## Verified baseline before this implementation
- Branch head: `5afaf1242b6d8e78e3a2050a132a6bb6e70e1878`.
- GitHub Actions run #26: `46767651759`, commit `5afaf1242b6d8e78e3a2050a132a6bb6e70e1878`, conclusion `success`.
- Job `build` completed successfully, including `Build debug APK` and `Upload artifact`.
- Artifact: `nextplayer-sub-debug-apk`, ID `15550432787`, size 169,389,809 bytes, SHA-256 `aa6cf3f13f67e259925e334ba750314be517b36241f40b2693f22a3b39912e88`, expires 2026-12-15.
- This is a pre-unification baseline, not the final test APK.

## Implementation in progress
- Rename the shared player/batch translator to `UnifiedSubtitleTranslator`.
- Migrate Gemini settings to explicit `gemini_keys` / `gemini_model` preferences. Existing `fallback_keys` / `fallback_model` values are read as migration input; the old custom endpoint is removed.
- Move word explanation HTTP calls into the shared Groq-first/Gemini-fallback translator.
- Expose word explanation through `AiSubtitleProvider` and the paused-subtitle inspection dialog.
- Correct the connection-test report's newline formatting.
- Build verification for this source milestone is pending.

## Verification checklist
- [ ] Unified translator compiles and Player + Batch use it.
- [ ] Word explainer is reachable from the Player subtitle inspection dialog and shares the provider chain.
- [ ] ML Kit / OpenRouter / legacy endpoint references absent from active source and dependency catalog.
- [ ] Groq primary and native Gemini fallback calls verified by actual API responses (requires user-configured keys; never log secrets).
- [ ] GitHub Actions build succeeds for the implementation commit.
- [ ] Fresh debug APK artifact exists for the final verified commit.

## Constraints
- Only `Chatgpt_dev`; never touch `main`.
- No paid provisioning or spending without explicit approval.
- Never claim a build, test, provider call, or artifact is verified without evidence.
