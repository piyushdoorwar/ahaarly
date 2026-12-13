# Architecture diagrams

The two SVGs are self-contained, with embedded vector service marks and no remote image dependencies. Open the corresponding uncompressed `.drawio` file in [diagrams.net](https://app.diagrams.net/) for editable nodes, labels, icons and connectors. Export an SVG with a white background after edits, replace the matching SVG, and update the detailed Mermaid reference in the root README if architecture changes. The overview diagrams consolidate some connections for readability; the collapsed Mermaid references retain the full service-level paths.

- `ahaarly-platform.drawio` / `ahaarly-platform.svg`: product, infrastructure, observability and deployment.
- `ahaarly-learning.drawio` / `ahaarly-learning.svg`: foreground execution and isolated, default-off learning foundations.

Both formats share the same layout. Vendor marks are embedded vector paths from [Simple Icons](https://github.com/simple-icons/simple-icons) (CC0 project; individual trademarks remain their owners' property). AWS and internal subsystem glyphs are generic vector symbols, not official AWS service artwork. Colors are vendor-inspired; diagrams do not imply endorsement. No credentials or private data belong in diagrams.

Solid paths represent implemented application/infrastructure or isolated control paths; dashed paths denote inactive/future integration or pending configuration acceptance. A new commit to main does not imply release or live acceptance. The learning model is not registered in production startup.
