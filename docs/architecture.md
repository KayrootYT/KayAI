# KayAI architecture and implementation contract

## Product direction

Native Android application using Kotlin and Jetpack Compose. Keep the client local-first: chat UI, local settings, local conversation storage and local task history should remain available without a hosted account. Do not fabricate AI responses when no provider is configured.

## Android modules (planned)

- `app`: app shell, navigation, onboarding, theme and dependency composition.
- `feature-chat`: conversation list, streaming messages, attachments, history and export.
- `feature-models`: provider catalog, model selection, API-key/BYOK status, capability and health checks.
- `feature-voice`: microphone permission, audio session state machine, STT/TTS, wake-word, VAD, AEC and interruption.
- `feature-memory`: local memory, semantic retrieval, review/edit/delete and optional sync.
- `feature-agents`: planning, tool registry, execution trace, approvals, cancellation and recovery.
- `feature-automation`: explicitly enabled accessibility workflows and app integrations.
- `feature-browser`: search, browser tabs and research summaries.
- `feature-phone`: separately gated notification, contact, call and messaging integrations.
- `feature-safety`: app lock, SOS, find-phone and privacy controls.
- `feature-files`: picker, import/export, local documents and backup.
- `core-data`: Room/DataStore, repositories and migrations.
- `core-network`: typed HTTP, streaming, timeout, retry and cancellation policies.
- `core-security`: Keystore-backed secrets, biometric gates and redaction.
- `core-design`: reusable Compose tokens, components and accessibility defaults.

Modules are a target decomposition, not a claim that all have been implemented in this first commit.

## Backend (new KayAI implementation)

- Auth/session API and account lifecycle.
- Provider adapter interface and model router.
- OAuth callback and token exchange for connectors.
- Encrypted connector token vault and revocation.
- Optional memory sync and backup with per-user isolation.
- Durable task queue and push/scheduled delivery.
- Rate limiting, abuse controls, secret/PII-redacted audit logs, health checks and metrics.
- Versioned OpenAPI contract, database migrations and contract tests.

Provider credentials must be user-supplied BYOK or stored server-side only with explicit consent. Never commit secrets or place a shared API key in the APK. No paid API access is represented as free.

## UI completeness contract

Every user-facing feature needs:
1. Discoverable screen/action.
2. Settings control for configurable behavior.
3. Permission explanation and live permission state if Android access is required.
4. Progress, status, cancellation, success and error UI for background work.
5. Safe default, recovery path and automated tests.

## Agent/tool safety

Classify tools by risk. Read-only tools may run under the user's configured policy. External side effects (send/post/call/purchase/install/delete/share) require a preview and explicit confirmation. Every task must have a stable ID, current state, cancellation signal, execution log and idempotency strategy.

## First milestone

Buildable Android Compose shell, CI debug build, no sensitive permissions, and honest disconnected-provider state. Next milestones add local persistence and provider adapters behind tests, then voice, memory, agents and optional device integrations.
