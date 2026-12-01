# Handoff — NextPlayer Sub AI Refactor

Updated: 2026-12-02
Branch: `Chatgpt_dev` (never work on `main`)

## Goal
Use SenseVoice for local ASR; Groq as primary translation provider and Gemini as fallback. Remove ML Kit translation and legacy OpenRouter/fallback plumbing. Preserve playback, subtitle presentation, batch SRT processing, cache behavior, and word explanation.

## Current verified baseline
- Branch head: `9db1c78656a8b10a45764cccc333aaf8f0068324` (CI workflow enable commit).
- Build run #10 previously succeeded and produced a debug APK artifact; that artifact predates this refactor and is not a validation of the target provider architecture.
- Current source still references `MlKitOfflineTranslator`, legacy `fallback_keys/fallback_model/fallback_url` settings, and `HybridGroqTranslator` fallback behavior.
- Player and batch pipelines currently instantiate the hybrid translator with ML Kit.
- Word explainer currently reads Groq plus legacy fallback settings.
- No refactor commit or new APK validation is recorded yet.

## Work plan / acceptance checklist
- [ ] Inspect the current translator/provider implementation, settings UI/data models, Gemini implementation or API patterns, and all call sites before coordinated edits.
- [ ] Implement unified provider flow: Groq primary; Gemini fallback on appropriate failures or incomplete responses. Keep credentials optional per provider and avoid exposing keys in logs.
- [ ] Remove ML Kit translator code and dependencies after verifying references are gone.
- [ ] Remove legacy OpenRouter/fallback config and UI; migrate or safely preserve existing settings where feasible.
- [ ] Route player, batch, and word-explainer requests through the agreed provider abstraction.
- [ ] Preserve playback, cue/cache/SRT, batch queue and export, and word-explainer behavior.
- [ ] Add/adjust tests for provider selection, fallback conditions, response parsing, and incomplete translation handling where test infrastructure allows.
- [ ] Run source/reference checks and GitHub Actions build; diagnose logs and fix build failures.
- [ ] Verify a fresh APK artifact exists for the refactor commit, then report commit, workflow, artifact and known limitations.

## Handoff policy
Update this file in the same commit or coordinated commits for each significant implementation milestone, major change, build/APK delivery, or important blocker. Include commit SHAs, test/build results (only verified facts), artifact details, next actions, and risks. Do not claim a build or test passed without evidence.

## Constraints
- Only branch `Chatgpt_dev`; do not modify `main`.
- No paid service, spending, or provisioning without explicit approval.
- Never fabricate build, test, or artifact status.


## Audit update — 2026-12-02 (verified source inspection)
- Verified branch head before this update: `aed4bc16625eb844a6e6f3c18623cc57c0f047c3`; branch remains `Chatgpt_dev`.
- Source audit confirms: `HybridGroqTranslator.kt` still performs Groq + configurable legacy endpoint + optional ML Kit; `AiSubtitleProviderImpl.kt` and `AiBatchManager.kt` construct it with `MlKitOfflineTranslator`; `SubtitleWordExplainer.kt` independently uses Groq then legacy fallback.
- `AiKeySettings` and `AiSettingsForm.kt` expose legacy fallback key/model/URL fields. `ApiKeySettingsStore.kt` persists those legacy values and custom prompt/glossary. App Gradle still includes ML Kit Translate 17.0.3 and Language ID 17.0.6.
- Gemini provider/configuration and migration have not yet been implemented. No refactor APK is verified.
- Risk: coordinated migration touches provider interface/settings UI/store/translation/player/batch/word-explainer and dependencies. Avoid partial removals that break the pipeline. Existing keys should be preserved safely during transition; do not log secrets.
- Next safe milestone: implement a unified translator with explicit Groq primary and Gemini fallback, settings migration (Gemini API key), testConnection diagnostics, then route player/batch/explainer and remove old fallback/ML Kit references/dependencies after callsite checks.
- Verification in this audit: GitHub source files fetched and inspected; no source code tests or build run performed in this update.
