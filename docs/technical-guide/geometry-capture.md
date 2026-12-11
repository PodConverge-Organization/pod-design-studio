---
title: Geometry capture producer protocol
---

# Geometry capture producer protocol

`capture-geometry=1` is an opt-in, single-object export evidence protocol for
the PodConverge producer. It is produced only for one non-WASM PNG or JPEG
export. The request must include a UUID `geometry-board-id`; `skip-children`,
multiple exports, `force-multiple`, SVG, PDF, WebP, and unsupported protocol
versions are rejected.

The successful Transit response adds `geometry-capture`, a JSON string (not a
nested Transit value). JSON uses stable kebab-case keys. The producer captures
the source file/page/selected-object/board IDs and the loaded `revn`/`vern`,
raw board and selected print-area geometry, source ancestry, and clipping
facts before the page is pruned. The file is loaded under a share lock so the
decoded pointer data and recorded revision are coherent. It does not retain
auth data or artwork/text payloads.

Geometry is emitted exactly as the native shape supplies it. `flip-x` and
`flip-y` are optional shape attributes and are omitted when absent; the
producer never synthesizes either flag. `points` has the native four corners,
and `transform`/`transform-inverse` use native `a`/`b`/`c`/`d`/`e`/`f` maps.
Any missing, non-finite, or malformed required geometry fails the capture.

The same render request carries that evidence through origin adaptation. The
`#screenshot-<object-id>` SVG holds the JSON while Playwright captures it.
`render` records `penpot-svg-object-bounds-v1`, exact object bounds, the
formatted viewbox and CSS dimensions from that bounds calculation, and the
actual original-to-render origin shift. Board/ancestor page-space clipping is
explicitly marked as **not applied after pruning**; clipping inside the
exported subtree remains represented. The exporter reads the SVG metadata and
the actual DOM rectangle/device scale together, then compares both before and
after the screenshot; the metadata attribute is never rewritten. This
identifies the fractional CSS screenshot rectangle without asserting a
supplier mapping.

The bitmap exporter reads SVG metadata before the screenshot and verifies it
is byte-for-byte unchanged afterward. It then binds the SHA-256, byte length,
decoded PNG/JPEG dimensions, format, device scale/requested scale to the
actual output bytes. Consumers must reject absent or malformed evidence.

Roll out this producer before the Symfony consumer. This evidence proves the
captured bytes and revision, but it does not qualify a supplier-coordinate
mapping: no x/y/scale/angle mapping is inferred or supplied. That residual
decision is a separate supplier-placement qualification requirement;
capture-only persistence is complete without that mapping.

See [the synthetic consumer fixture](geometry-capture-fixture.json) for the
complete shape. It is generated from the native `cts/setup-shape` /
`ctp/make-empty-page` capture test scene and deterministic raster facts, not
from consumer-shaped geometry.


The checked-in fixture is synthetic, not a Printify fixture or a historical export.
Regenerate it from `common/` with `clojure -M:dev -m common-tests.export-geometry-fixture`.
The generator uses native Penpot page/shape constructors, source capture, origin
adaptation and bounds, and reads the paired 1x1 PNG for its actual dimensions/digest.
Its 1x1 CSS rectangle at device scale 1 is consistent with those bytes. Exporter
tests use the production binding function and reject changed revision, missing
stamp, wrong identity, scale and dimension mismatch. The original SVG stamp and
DOM rectangle are compared before/after the screenshot; metadata is not rewritten
on the SVG. Chromium clip rounding can differ by at most one physical pixel from
CSS extent times device scale; this record retains both facts, without inventing
a pixel-to-placeholder transform.
