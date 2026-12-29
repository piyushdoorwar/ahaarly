# Architecture diagrams

The two SVGs are self-contained, with embedded vector service marks and no remote image dependencies. Open the corresponding uncompressed `.drawio` file in [diagrams.net](https://app.diagrams.net/) for editable nodes, labels, icons and connectors. Export an SVG with a white background after edits, replace the matching SVG, and update the detailed Mermaid reference in the root README if architecture changes. The overview diagrams consolidate some connections for readability; the collapsed Mermaid references retain the full service-level paths.

- `ahaarly-platform.drawio` / `ahaarly-platform.svg`: product, infrastructure, observability and deployment. The Android box names what crosses into the phone boundary from other apps: photos and plain text shared into today's draft (DC-19), read as untrusted and never sent by themselves. DataStore includes the account/session-scoped credits display cache (NV-12a); the hosted ledger remains authoritative. The Room node includes the damaged database that a restore moves aside for 30 days (QR-03) and the copy of the current data a restore writes for 7 days so it can be undone (BK-31), both in app-private, never-backed-up storage. Play Integrity (spec 42) is drawn as log-only: the play-flavor token request on the phone, the API's in-process capture queue and decode worker, and the dashed decode path to Google's Play Integrity API, which stays not configured until the operator sets the service account key and Cloud project number. Play Billing (spec 43) is drawn dashed as not configured: the play-flavor purchase screen on the phone, the API's billing service (purchase verify / grant / consume, notification worker, retry job and daily voided poll), its outbound calls to the Google Play Developer API, and the inbound Pub/Sub push to `/api/play/rtdn`, a new trust boundary authenticated by a Google-signed token. Its stores (`credits.play_purchases`, `credits.play_events`, `credits.play_account_refs`) are part of the PostgreSQL node.
- `ahaarly-learning.drawio` / `ahaarly-learning.svg`: foreground execution and isolated, default-off learning foundations.

## Required maintenance (ARCH-01)

This is a completion criterion, not optional follow-up work. See the approved
[architecture specification](../../spec/01-architecture.md#architecture-documentation-maintenance).

- Assess the impact of every change, including small additions or removals of
  architectural components, service dependencies, caches, data flows, authentication
  boundaries, deployment, monitoring, or learning safety/lifecycle controls.
- Update the affected `.drawio` source, export or regenerate its matching `.svg`,
  and update the root README's corresponding Mermaid reference and affected architecture
  and rollout text in the same implementation change.
- Preserve unaffected connections. Confirm nodes, labeled paths, direction, data ownership,
  failure/fallback paths where relevant, and implemented/default-off/planned status
  against the actual code and configuration. Inspect the SVG rendering and editable source;
  check README links, readable labels, self-contained icons and source/export consistency.
- If there is no architectural impact, leave diagrams unchanged; state that assessment
  where relevant. Do not draw hypothetical services as live or include private data.

For example, a future barcode cache would require the platform diagram to show the
cache and lookup path, its relationship to the authoritative catalog, fallback and
invalidation as appropriate, and its deployment boundary. This example does not
approve or introduce a cache.

Both formats share the same layout. Vendor marks are embedded vector paths from [Simple Icons](https://github.com/simple-icons/simple-icons) (CC0 project; individual trademarks remain their owners' property). AWS and internal subsystem glyphs are generic vector symbols, not official AWS service artwork. Colors are vendor-inspired; diagrams do not imply endorsement. No credentials or private data belong in diagrams.

Solid paths represent implemented application/infrastructure or isolated control paths; dashed paths denote inactive/future integration or pending configuration acceptance. A new commit to main does not imply release or live acceptance. The learning model is not registered in production startup.
