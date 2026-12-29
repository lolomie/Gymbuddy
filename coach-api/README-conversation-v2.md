# Conversation beta contract candidate (disabled, no hosted change)
V2 is a separate consent and fresh invite/device key, not an upgrade of a V1 enrollment.
Same POST /api/coach, same beta enrollment/verify/revoke fields with consent "coach-cloud-v2".
Ask exactly:
{"mode":"beta","action":"ask","consent":"coach-cloud-v2","question":"Wie gestalte ich mein Training abwechslungsreicher?","style":"Mentor","facts":null,"previewConfirmed":true}
The UI must show the exact question, style, optional aggregate before every send, let the user edit/remove them,
and require affirmative send. No automatic retries or transmission from offline questions. Facts are null or V1
aggregate only; prior conversational context must not be automatically appended. Max 420 characters / 600 UTF-8 bytes.
No identity, precise weight, private notes, healthcare, images, CREW or history. Text checks are conservative and incomplete;
they do not guarantee de-identification or safe answers. Explicitly explain this, do not claim anonymity.
Provider response 200 {"answer":"..."} or existing 401/429/502/503/504. V2 request filtered/invalid → 400
{"error":"conversation_not_supported"}: stay local; explain not to share health/identity and seek qualified
help for injury/medical questions. No question echoed. Non-200 means local-only, never auto-send another provider.
Model gets bounded user question and coarse facts only, no identifiers or consent token, no external tools, no persistence
or prompt logs. Model output may be inaccurate; training principles only and no consequential decisions, use local
deterministic training calculations. Privacy/health processing and provider terms review required before enabling.
All existing flags remain off. Additional independent COACH_CONVERSATION_ENABLED=true gate required after approval.
Admin migration db/migration.conversation-v2.sql is a **candidate** for existing isolated schema. It does not activate role,
add users, change privileges or alter quotas; existing V1 records cannot silently receive V2 permission. New invite +
new random device key needed for V2, no automatic consent migration. Existing limits (3/day/device, 1/min, 100/day globally)
are shared, and provider hard Free cap applies. This is a conservative conversational trial, not unlimited chat.
