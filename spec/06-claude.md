# 06 Claude integration

Status: Approved

All calls go to the Messages API through the official Java SDK, with my key, from the
phone. No proxy.

## Request assembly (chat)

- CL-01 Order is fixed so the cache prefix stays stable *(test: RequestPlan)*:
  1. `tools`: the static tool set for the chat (`propose_food_entries`,
     `request_app_action`, and the lookup tools of spec 15; skills in spec 22).
  2. `system` block 1: the static system prompt (in the repo, no personal data).
  3. `system` block 2: profile summary + my notes. **Cache breakpoint here.**
  4. `system` block 3: relevant my foods (changes per call, after the breakpoint).
  5. `messages`: the day's thread, replayed verbatim, then the new user turn.
     Top-level automatic caching is also on, so repeat turns within a day read the thread
     from cache.
- CL-02 Nothing volatile (current time, request ids) goes before the breakpoint. The current
  date and time go in the new user turn as a short line: `Date: 2026-12-06 (Sat), now 13:05`.
- CL-03 User turns carry text and images (`image` blocks, base64 JPEG). Images from earlier
  turns stay in the replayed history (they are cached after the first send).
- CL-04 Model from settings; `max_tokens` 16000; `thinking` omitted (adaptive is the default
  on current models); `output_config.effort` from settings. No `temperature`.

## The tool

- CL-05 One client tool, hand-written schema, `strict: true`, `tool_choice: auto`
  (forced tool choice is rejected by current models):

```json
{
  "name": "propose_food_entries",
  "description": "Propose food log entries for the user to review. Call this whenever you can estimate one or more foods the user ate. Ask a short question in text instead when the meal is too ambiguous to estimate.",
  "strict": true,
  "input_schema": {
    "type": "object",
    "additionalProperties": false,
    "required": ["items"],
    "properties": {
      "items": {
        "type": "array",
        "items": {
          "type": "object",
          "additionalProperties": false,
          "required": ["name", "quantity", "unit", "meal_type", "kcal", "protein_g",
                       "carbs_g", "fat_g", "fiber_g", "extra_nutrients", "confidence",
                       "my_food_id", "eaten_at_local", "note"],
          "properties": {
            "name": {"type": "string"},
            "quantity": {"type": "number"},
            "unit": {"type": "string"},
            "meal_type": {"type": "string", "enum": ["breakfast", "lunch", "dinner", "snack", "unknown"]},
            "kcal": {"type": "number"},
            "protein_g": {"type": "number"},
            "carbs_g": {"type": "number"},
            "fat_g": {"type": "number"},
            "fiber_g": {"type": "number"},
            "extra_nutrients": {
              "type": "array",
              "description": "Other nutrients you can estimate with reasonable confidence, in the unit listed in the system prompt. Omit rather than guess.",
              "items": {
                "type": "object",
                "additionalProperties": false,
                "required": ["nutrient", "amount"],
                "properties": {
                  "nutrient": {"type": "string", "enum": ["<the 37 catalog keys from 02, generated from NutrientCatalog>"]},
                  "amount": {"type": "number"}
                }
              }
            },
            "confidence": {"type": "string", "enum": ["low", "medium", "high"]},
            "my_food_id": {"type": ["string", "null"], "description": "Id of a matching item from My foods, or null"},
            "eaten_at_local": {"type": ["string", "null"], "description": "HH:mm if the user said when, else null"},
            "note": {"type": ["string", "null"], "description": "Key assumption, max 12 words"}
          }
        }
      }
    }
  }
}
```

- CL-05d Field requirements, validators, and per-skill guides for every tool follow
  [22 Assistant skills](22-assistant-skills.md). Where 22 changes a contract (SK-12,
  SK-15, SK-21), it supersedes the schema shown above.
- CL-05a The nutrient enum and the unit table in the system prompt are generated from
  `NutrientCatalog` at build time of the request, so schema, prompt and storage cannot drift.
  The tool definition is still byte-identical between calls (cache-stable). *(test)*
- CL-05c Every strict schema sent in one request stays within the API's grammar limits:
  at most 16 union-typed parameters (type arrays or `anyOf`) and at most 24 optional
  parameters, counted across all strict tools in the request. Prefer an optional
  (non-required) field over a nullable one when the field is usually absent, and parse
  a missing field the same as null. *(test)*
- CL-05b The system prompt tells Claude to always fill the five core values, and to add
  extras only when it can estimate them sensibly: from a nutrition label in a photo, a my
  food that has them, or well-known values (sugar, saturated fat, sodium, cholesterol for
  common dishes). Unknown stays absent, never zero.
- CL-06 Parsing *(test: ProposalParser)*: the tool input is parsed with kotlinx.serialization
  from its JSON string, never by string matching. Numbers are rounded (kcal to 1, grams to
  0.1, mg and mcg to 0.1); negatives and NaN are rejected; unknown or duplicate nutrient
  keys are dropped; an unknown `my_food_id` is dropped; an empty `items` array is treated
  as "no proposal". A parse failure shows "Couldn't read Claude's
  estimate" with Retry, and is logged without content.
- CL-07 Each parsed item becomes a `food_entry` with `status=proposed`, linked to the
  assistant message.

## Closing the tool loop

- CL-08 A `tool_use` block must be answered in the next user turn sent to Claude. The
  app prepends a `tool_result` for each open `tool_use` to the next message I send:
  `{"status":"confirmed"|"discarded"|"pending", "items":[final values]}`. This tells
  Claude what I actually logged, including my edits. Only a confirmed result includes
  item values (D-04). Review, Save, and Discard work
  locally. Once sent, the tool result stays fixed in the recorded user turn.
  A `discarded` result carries `"reason": "user_discarded"` (SK-08). A call the app
  rejects is answered in the same turn with an `is_error` result instead (SK-04, SK-05).
- CL-09 Assistant content blocks (including thinking blocks) are stored verbatim in
  `message.api_content` and replayed unchanged. The thread is append-only: no earlier
  message is ever edited or removed in what is sent (current models check this).
- CL-09a Exception: once a day's photos are removed by retention (DC-14), that day's
  history can no longer be replayed exactly. Chatting on such a day replays earlier turns
  as plain text only (no thinking blocks; each removed photo becomes
  `[photo removed after N days]`). The exact accepted shape is verified against the API
  at M3 and recorded in `decisions.md`.

## Responses and errors

- CL-10 Check `stop_reason` before reading content: `end_turn` / `tool_use` are normal;
  `max_tokens` shows "Reply was cut off" with Retry; `refusal` shows a neutral "Claude
  couldn't help with that message" and records nothing.
- CL-11 Server-side refusal fallback (`fallbacks: "default"`, beta header) is enabled if the
  pinned SDK version supports it; logged in `decisions.md` either way.
- CL-12 SDK typed exceptions map to messages: 401 "Key rejected, check Settings", 429
  "Rate limited, try again shortly", 5xx/overloaded "Claude is busy, Retry", network
  "No connection". The SDK's own retries (default 2) stay on. An overloaded error
  that arrives mid-stream also shows "Claude is busy". Any other API error shows
  "Claude rejected the request (<status>): <the API's error message>", trimmed to 200
  characters, so a bad request can be diagnosed from the screen. The API message never
  contains the key and is not logged. A failure inside the app before or after the
  call shows "Claude could not process the request (<error kind>)".
- CL-13 Every successful call writes a `usage_log` row (spec 10).

## Summary calls (spec 08)

- CL-14 Day and profile summaries are separate, non-streaming calls with no tools and a
  plain-text answer, using the summary model (ST-07a, default the current Haiku) at effort
  `low`.

## Logging

- CL-15 Never log request or response bodies, image data, or headers. Log only purpose,
  model, status code, token counts and `request_id`.
