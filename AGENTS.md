# AGENTS.md - HYPERTROPHY Execution Directives

## 1. Environment & Platform Constraints
- Host OS: Windows 11/10. Always use `.\gradlew.bat` (never `./gradlew`) for Android builds and tests.
- Repository root must remain short (e.g., `C:\dev\hypertrophy`) to avoid Windows MAX_PATH issues during NDK/Gradle compilation.
- ZERO PAID UTILITIES: Never introduce paid APIs, paid SaaS dependencies, or cloud build services (no EAS, no paid TTS, no paid 3D APIs). All AI pose detection, voice coaching, and 3D rendering must execute 100% locally on the Android device.
- NO EMOJIS anywhere in source code, UI strings, comments, commit messages, or documentation.

## 2. Design System Invariants (Phoenix UI)
- Typography: One family only, Hanken Grotesk, bundled in `core/designsystem/src/main/res/font/`
  (Regular, Medium, SemiBold, Bold, ExtraBold; license in `core/designsystem/OFL-HankenGrotesk.txt`).
  - ExtraBold display, Bold titles, Regular body, tracked SemiBold labels, per the Figma scale.
  - `PhoenixMonoTextStyle` is the same family with `fontFeatureSettings = "tnum"` for live rep
    counters, rest countdown timers, weights, and tempo ratios. Do not add a second typeface.
- Brand source of truth: Figma "Hypertrophy — Brand Identity & Android UI". The palette below mirrors it.
- Dual Theme Support: Every screen and custom Canvas component must support both Light ("Daylight Ash") and Dark ("Obsidian Forge") via `LocalPhoenixColors`.
  - Dark Tokens (Obsidian): Canvas `#080808`, Surface/Carbon `#141414`, Elevated `#1D1D1D`, Border `#2A2927`, TextPrimary/Chalk `#F5F2ED`, TextSecondary `#8C898C`.
  - Light Tokens (Chalk): Canvas `#F7F5F2`, Surface `#FFFFFF`, Elevated `#EFEBE4`, Border `#DED8CE`, TextPrimary `#0E0E10`, TextSecondary `#5C5A55`.
  - Brand/Semantic Tokens: Ember `#FF6A2B` (primary action and active state), Heat `#F04438`
    (intensity, error, overload), Flare `#FFC247` (peak state and highlights). Ember and Heat are
    the only action colours; there is no crimson or gold brand accent.
- Motion & Transitions: Use Compose `SharedTransitionLayout` for card-to-workout morphs, custom Compose `Brush.sweepGradient` animated ember rings for timers, and haptic feedback (`HapticFeedbackType.LongPress`) on rep completion and PR detection.

## 3. Architectural Invariants
- Offline-First Rule: The UI NEVER reads directly from the network. UI observes Room `Flow<T>` queries. Network responses write to Room; user actions write to Room + `sync_outbox` table and trigger `SyncWorker`.
- Single Identity: Clerk is the only auth and the only identity. Room rows, `sync_outbox` rows, and
  every network request are scoped to the signed-in Clerk user id. There is no device-local identity
  and no second sign-in path.
- Cloudflare D1 Read/Write Discipline: Always add composite indexes on `user_id`, `squad_id`, and `created_at`. Batch workout set uploads into a single JSON payload per completed session rather than 1 HTTP write per set to stay well inside D1 free-tier daily limits.
- Privacy-First AI: Camera frames (`ImageProxy`) are processed in memory by MediaPipe `PoseLandmarker` and immediately closed (`imageProxy.close()`). Never save, record, or transmit camera frames or raw landmark streams over the network (only transmit compact workout summary metrics or rep count ticks).

## 4. Verification Protocol
- Backend verification: `cd backend && npx tsc --noEmit && npx wrangler deploy --dry-run`
- Android unit/kinematics verification: `cd android && .\gradlew.bat testDebugUnitTest`
- Android build verification: `cd android && .\gradlew.bat assembleDebug`
- Never mark a phase complete until all commands above exit with code `0`.
