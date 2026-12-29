# GYM.OS public Coach quota prototype — not deployed

The Android app must remain usable without sign-up or a network. An explicitly
enabled and separately consented public Coach may eventually use a random
per-installation key, independent of CREW or other developer pilot keys. The
prototype retains only hashed keys, counters, replay identifiers and expiration
times. It has no training history, raw identity or custom IP logging. This is
pseudonymization rather than anonymization. Model provider and platform metadata
have separate terms. No provider binding or production deployment is configured.

The private SQLite Durable Object is intended to serialize all enrollment,
request claims and revocation. The account-wide target is at most 100 requests
per UTC day and 8,000 reserved neurons; each enrolled installation is limited to
three requests/day and at least 60 seconds between calls, including midnight.
These are upper bounds, not guaranteed availability. The provider free limit
still applies across the account. No retry/refund after any attempted inference.

Run `node prototype.test.mjs` with Node supporting built-in node:sqlite. It tests
the synchronous transaction adapter in memory; it does not prove actual
Cloudflare runtime or concurrent RPC behavior.

Release blockers: native runtime/SQLite migration verification, verified
conservative provider-token and current neuron-price reservation, actual
Turnstile verification and challenge issuance/rate-limiting, retention alarms,
privacy and semantic safety review, source-grounded questions, provider agreement
and separate bounded production approval. Vercel protected developer pilot stays
separate. No public activation or paid resource is authorized by this source.

## Stage 2: fixed public information topics (locked)

The hypothetical public wire accepts a canonical topic ID and style, not a free
question. Ten source-backed topics mirror the Android curated registry. The
primary response and evidence IDs are deterministic; a future model may choose
one of two approved supplementary sentences, explicitly identified as
model-selected. This does not claim an unrestricted generative coach.
`native.test.mjs` uses only an injected synthetic binding to test the parser,
strict exact supplement allowlist, fixed model ID, no retry and cost estimate.
The token bound is an unverified hypothesis because provider chat-template
overhead is not documented/proven; a production binding and reservation remain
intentionally unreachable. No raw personal or training data is accepted by
this prototype. Run `node native.test.mjs` and `node prototype.test.mjs`.
