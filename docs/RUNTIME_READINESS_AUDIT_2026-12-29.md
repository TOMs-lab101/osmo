# OSMO Runtime-Readiness Audit — 2026-12-29

Scope: `C:\dev\OSMO` (android module, package `ai.osmo`). Audit-only: no source files were
modified during this pass. Verification was done by building, running the JVM test suite, and
exercising the app on a Pixel 7 emulator (API 37 system image, `emulator-5554`).

---

## 1. Verified baseline (what already works)

| Check | Result | Evidence |
|---|---|---|
| `assembleDebug` | PASS | `BUILD SUCCESSFUL`, `app-debug.apk` (25 MB, `ai.osmo` v0.1.0, minSdk 28) |
| Install on emulator | PASS | `adb install -r` → `Success` |
| Launch / cold start | PASS | `topResumedActivity=ai.osmo/.MainActivity`; zero `AndroidRuntime:E` entries in logcat |
| UI renders | PASS | Screenshot: header "Osmo / PHONE ASSISTANT", empty-state mascot, "Message Osmo" input, disabled mic stub, Send button |
| Provider add flow | PASS | Form submit → card shows "Key saved", probe status updates in-place |
| Model discovery | PASS | OpenRouter probe → "Connected · 491 models found"; model list scrolls and renders |
| Model selection | PASS | Tap on model row selects it (highlight) and hands it to ConversationViewModel |
| AI turn end-to-end | PASS | With a dummy key: real HTTPS POST → honest `[AUTHENTICATION] Provider rejected credentials (HTTP 401)` NOTICE in chat (no fake responses) |
| Phone-command path | PASS | Typed "open settings" → accessibility service launched `com.android.settings` (verified via `topResumedActivity`) |
| Accessibility service | PASS | Registered in manifest + `res/xml`, resolvable by system, binds when enabled in Settings > Accessibility |
| Config/credential persistence | PASS | After `am force-stop` + relaunch: provider card, "Key saved", and probe state all restored from SharedPreferences + Android Keystore |
| Conversation persistence | FAIL (by design gap) | After restart the chat resets to the empty state — messages are memory-only |

---

## 2. Prioritized bug list

### P1 — Unit-test suite does not compile (blocks all testing)
- **File:** `android/app/src/test/kotlin/ai/osmo/ui/SettingsViewModelTest.kt` (untracked WIP)
- **Symptom:** `:app:compileDebugUnitTestKotlin` FAILS with 8 errors; therefore
  `:app:testDebugUnitTest` cannot run and the 226-test baseline cannot be re-verified.
- **Root causes (exact compiler output):**
  1. Lines 4–8: `import ai.osmo.provider.ConnectionStatus…` — `ConnectionStatus` is declared in
     `ai.osmo.ui` (`ui/SettingsViewModel.kt:28`), not in `provider`.
  2. Line 28: `import kotlinx.coroutines.test.testScheduler` — no such top-level symbol;
     `testScheduler` is a member of `TestScope` in coroutines-test 1.9.0.
  3. Line 54: `CoroutineDispatcher` unresolved — missing `import kotlinx.coroutines.CoroutineDispatcher`.
  4. Line 317: `viewModel(ProviderRuntime(...))` called with 1 arg; the helper
     `viewModel(runtime, dispatcher)` requires the dispatcher (no default value).
- **Note:** the sibling WIP files `AnthropicProviderTest.kt` and `FakeSharedPreferences.kt`
  compile cleanly; only `SettingsViewModelTest.kt` blocks the suite. The two modified
  production files (`OsmoApplication.kt`, `ProviderRuntime.kt` — DI refactor injecting
  `CredentialStore` + `SharedPreferences`) are sound and build fine.

### P2 — Provider "edit" flow is unreachable from the UI
- **Files:** `ui/SettingsScreen.kt` (ProviderCard), `ui/SettingsViewModel.kt:247`
- **Evidence:** `SettingsViewModel.editProvider(id)` exists, is exercised by tests, and the
  screen renders an "Edit provider" header when `editingProviderId != null` — but no
  composable ever calls `editProvider`. `grep editProvider` in `ui/SettingsScreen.kt`
  returns nothing. Users can add/remove providers but cannot edit one without delete+re-add
  (which loses the saved key because `removeProvider` deletes the credential).

### P2 — Cleartext HTTP to local providers is blocked
- **File:** `android/app/src/main/AndroidManifest.xml`
- **Evidence (device):** provider at `http://10.0.2.2:8765/v1` probed →
  `Connection failed (NETWORK): Network request failed: Cleartext HTTP traffic to 10.0.2.2 not permitted`.
- **Root cause:** no `android:networkSecurityConfig` / `usesCleartextTraffic` declared;
  targetSdk 36 defaults block cleartext. Local runtimes (Ollama, LM Studio, vLLM on LAN —
  an explicit OSMO goal in README) use `http://`.
- **Minimal fix:** add a network security config permitting cleartext (optionally scoped to
  `*.local`/private ranges) or set `android:usesCleartextTraffic="true"`; document the trade-off.

### P3 — Selected model and conversation are memory-only; `defaultModel` never applied
- **Files:** `conversation/ConversationViewModel.kt:102` (`selectedModel` in-memory),
  `conversation/ConversationEngine.kt` (in-memory `mutableListOf<Message>`),
  `provider/ProviderRuntime.kt` (`defaultModel` persisted but never read back).
- **Evidence:** after restart, chat is empty and model selection is gone (device-verified).
  Settings UI promises "Pre-selected automatically when this provider is set active"
  (`SettingsScreen.kt:169`) — but no code path consumes `config.defaultModel`; grep shows it
  is only written/persisted. The UI copy is currently a false promise.
- **Impact:** every app restart forces the user to reopen Settings and re-pick a model;
  all conversation history is lost.

### P3 — Gemini probe can report a misleading "Connected · 0 models"
- **File:** `provider/GeminiProvider.kt` (`listModels`, ~line 158)
- **Evidence (device):** an OpenRouter endpoint saved with protocol `GEMINI_NATIVE` probed
  "Ok" with 0 models, because Gemini's parser reads the `models` field and tolerantly returns
  `emptyList()` when the field is absent — while OpenRouter actually returns `data`.
- **Impact:** wrong-protocol setups show a green "Connected" with no models, hiding the
  misconfiguration. Tolerant parsing is good; silent emptiness on an unexpected shape is not.
- **Minimal fix:** when the payload parses but has neither `models` nor a recognisable list
  field, throw `ProviderException.BadResponse` (or return a status that says "0 models —
  unexpected response shape") instead of bare success.

### P4 — Known stubs / gaps (documented, not regressions)
- Voice input: mic button hard-wired to `MicrophoneUiState.UNAVAILABLE`, no
  `RECORD_AUDIO` permission in manifest (`ui/OsmoApp.kt:381`, `ui/ConversationStates.kt:42`).
- Voice output / TTS: absent.
- Instrumented/UI tests: no `androidTest` source set.
- No in-app shortcut to the accessibility permission screen (`Settings.ACTION_ACCESSIBILITY_SETTINGS`
  is never started); the in-chat notice tells users where to go manually.
- Stale pre-rebrand accessibility entry: test device still had
  `ai.anibus/ai.anibus.control.AnibusAccessibilityService` enabled before OSMO's was turned on —
  on a phone that previously had Anibus, users may see two similarly-named services.
- Notifications handling: absent.

---

## 3. AI provider connectivity — flow trace (Settings → runtime → adapter)

The chain is healthy; the "broken connection" symptoms reduce to the P1/P2/P3 items above:

1. **SettingsViewModel** (`ui/SettingsViewModel.kt`) collects `ProviderRuntime.version`;
   every add/edit/credential change triggers `syncFromRuntime()` → auto-probe of new providers.
2. **ProviderRuntime** (`provider/ProviderRuntime.kt`) persists non-secret config
   (id, displayName, baseUrl, protocol, manualModels, defaultModel) as a JSON array in
   SharedPreferences `Osmo_provider_configs`; secrets go to `CredentialStore`.
3. **CredentialStore** (`provider/CredentialStore.kt`, `SecretKeystoreStore.kt`): AES-GCM-256
   keys inside Android Keystore (alias `Osmo-p<providerId>`), fresh 12-byte IV per save,
   Base64 ciphertext in `Osmo_provider_credentials` prefs. Secrets are `CharArray`, zeroized
   after use; never logged. **This layer verified working on device** (key saved → probe used it).
4. **buildProvider** maps `ApiProtocol` → `OpenAiProvider` / `GeminiProvider` / `AnthropicProvider`,
   each with `HttpUrlTransport` (direct `HttpURLConnection`, device-to-provider, no proxy).
5. **Error taxonomy** maps HTTP status once in `HttpTransport.mapFailure`
   (401/403→Auth, 429→RateLimited, 400/422→InvalidRequest, 5xx→Server) — verified live:
   dummy key produced `[AUTHENTICATION] ... (HTTP 401)` in chat.

Verdict: credential storage, config, auth-header construction, and response parsing are all
functional. The connectivity complaints trace to (a) the test-suite compile break hiding
regressions, (b) cleartext blocking for local endpoints, (c) unreachable edit flow, and
(d) model selection not persisting.

---

## 4. Data architecture audit

**Current state**
- Persisted: provider configs (SharedPreferences), API keys (Android Keystore + encrypted prefs).
- Memory-only: conversation messages (`ConversationEngine`), selected model
  (`ConversationViewModel.selectedModel`), discovered model lists (SettingsViewModel cache).
- No Room, no DataStore, no database of any kind.

**Assessment**
- SharedPreferences-for-config and Keystore-for-secrets are the right tools at this scale;
  no reason to replace them.
- Room is justified for conversations (relational, growing, queryable by thread) — a
  hand-rolled JSON blob in prefs would work but Room gives pagination and indexed history.
- DataStore (Preferences) fits the small key-value state: last selected model per provider,
  last active config id.
- Android Keystore: already correct for secrets; keep as-is.
- **No backend (Supabase etc.) is required**: everything is device-local user data; a
  local-first design satisfies the README's "users retain control" principle. A backend
  would only become justified for multi-device sync or hosted inference — neither is a
  current requirement.

**Proposed local-first schema (Room)**

```
conversations
  id                 TEXT PRIMARY KEY      (UUID)
  title              TEXT                  (nullable; derived from first user message)
  provider_config_id TEXT                  (FK → configs, nullable)
  model_id           TEXT                  (nullable; last model used in this thread)
  created_at         INTEGER               (epoch millis)
  updated_at         INTEGER

messages
  id                 INTEGER PRIMARY KEY AUTOINCREMENT
  conversation_id    TEXT NOT NULL         (FK → conversations.id, indexed)
  role               TEXT NOT NULL         (USER | AGENT | SYSTEM)
  text               TEXT NOT NULL
  created_at         INTEGER NOT NULL

model_cache          (optional)
  provider_config_id TEXT PRIMARY KEY
  models_json        TEXT                  (discovered model list)
  discovered_at      INTEGER
```

**Data-flow diagram**

```
 SettingsScreen ──> SettingsViewModel ──> ProviderRuntime
                        │                    ├── configs: SharedPreferences (non-secret)
                        │                    └── secrets:  SecretKeystoreStore (AES-GCM, Keystore)
                        │                          │
 ConversationScreen ──> ConversationViewModel      v
                        │                    buildProvider(protocol)
                        │                          │
                        │                    OpenAi | Gemini | Anthropic adapter
                        │                          │
                        │                    HttpUrlTransport ──> provider HTTPS endpoint
                        │
                        ├──> ConversationEngine ──(proposed)──> Room DAO ──> conversations/messages
                        └──> selectedModel ───────(proposed)──> DataStore prefs
                        
 Phone commands / model tool calls:
 ConversationViewModel ──> ControlCoordinator ──> TaskExecutor ──> OsmoAccessibilityService
                                   (ActionPolicy verdicts + typed approval state machine)
```

---

## 5. AI functionality inventory (implemented / partial / stub / missing)

**Implemented & device-verified:** provider registry UI (add/remove), masked key entry with
zeroization, connection probes, model discovery (491 models via OpenRouter), model selection,
OpenAI-compatible adapter (chat + SSE streaming + tool calls), Gemini adapter, Anthropic
adapter (untested until P1 fix unblocks the suite), Keystore secret storage, strict command
grammar, action policy + approval state machine, sensitive-screen guard, 9-tool phone catalog,
accessibility-driven execution (open app/settings/URL, find-and-tap, scroll, home/back, type).

**Partial:** Anthropic provider (code complete, `AnthropicProviderTest.kt` written but suite
blocked by P1); streaming (OpenAI/Gemini tested, Anthropic untested); model discovery caching
(not implemented — re-probes on every Settings open).

**Stubbed:** voice input (mic button disabled, no permission), `defaultModel` auto-selection
(UI copy exists, logic missing).

**Missing:** TTS/voice output, conversation persistence (Room), selected-model persistence,
instrumented tests, notifications, accessibility-settings deep link from app.

---

## 6. Minimal repair plan (for approval — nothing implemented yet)

1. **P1 — Fix `SettingsViewModelTest.kt`** (4 small edits): correct `ConnectionStatus`
   imports to `ai.osmo.ui`, drop the `testScheduler` import (use `TestScope.testScheduler`),
   add `import kotlinx.coroutines.CoroutineDispatcher`, pass a dispatcher at line 317.
   Expected result: full suite compiles; 226+ tests run; Anthropic adapter gets verified.
2. **P2 — Add an "Edit" button** to `ProviderCard` calling `viewModel.editProvider(config.id)`.
3. **P2 — Allow cleartext**: add `res/xml/network_security_config.xml` (cleartext permitted,
   optionally limited to private-IP ranges) + `android:networkSecurityConfig` in manifest.
4. **P3 — Persist model selection & apply `defaultModel`**: store last selected
   (providerId, modelId) in SharedPreferences/DataStore; on provider activation, auto-select
   `config.defaultModel` when present (making the existing UI copy true).
5. **P3 — Gemini probe honesty**: surface "unexpected response shape" instead of silent
   0-model success when neither `models` nor a known list field is present.
6. **Phase 2 (bigger, after 1–5 are green):** Room persistence for conversations/messages
   per the schema above; conversation list UI.

Out of scope for this pass (per instructions): new AI features, architecture expansion,
dependency upgrades, rewrites of working adapters.

---

## 7. Device-testing report

- **Device:** Pixel 7 AVD, emulator-5554, API 37 system image, 1080x2400.
- **Build:** debug APK installed via `adb install -r`; launched via `am start -n ai.osmo/.MainActivity`.
- **Stability:** no crashes, no ANRs, no `AndroidRuntime:E` logcat entries across the whole
  session (add providers, probe, select model, chat, phone commands, force-stop, relaunch).
- **Functional passes:** provider add/probe/model-select/chat-turn/phone-command paths all
  exercised and confirmed via UI dumps + screenshots.
- **Functional failures observed:** cleartext-HTTP provider blocked (P2); model selection and
  chat history lost across restart (P3); edit flow unreachable (P2).
- **Cleanup:** emulator killed, fake local provider server stopped, no repo source files changed
  (only `graphify-out/` rebuilt and this report added).
