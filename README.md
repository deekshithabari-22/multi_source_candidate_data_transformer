# Multi-Source Candidate Data Transformer

Turns messy candidate data from **many sources at once** into **one clean, canonical, deduplicated
profile per candidate** — with normalized formats, **provenance** (where each value came from) and
**confidence** (how much we trust it). Guiding principle: **wrong-but-confident is worse than
honestly-empty**, so unknown values become `null` — never invented.

> Stage 1 design one-pager: [`docs/DESIGN.md`](docs/DESIGN.md) (Markdown) and
> [`docs/design_onepager.html`](docs/design_onepager.html) → rendered to
> [`docs/YourFullName_YourEmail_Eightfold.pdf`](docs/YourFullName_YourEmail_Eightfold.pdf)
> *(rename to `<YourFullName>_<YourEmail>_Eightfold.pdf` before submitting).*

---

## What it does

```
detect → extract → normalize → cluster(dedup) → merge(+confidence) → validate → project-to-output
```

| Stage | Responsibility |
|-------|----------------|
| **detect** | Infer each source's type from filename + content sniff |
| **extract** | Map each source's shape onto a per-source record (never throws on garbage) |
| **normalize** | Phones → **E.164**, dates → **YYYY-MM**, country → **ISO-3166 alpha-2**, emails validated |
| **cluster** | Union-find dedup: strong keys (email, phone) first; name is a weak, careful key |
| **merge** | Fold a cluster into one canonical record with **provenance + confidence** |
| **validate** | Assert canonical invariants (E.164, ISO-2, YYYY-MM, confidence ∈ [0,1]) |
| **project** | Render the output shape requested by a runtime config |

### Sources implemented (≥1 from each group)

- **Structured:** Recruiter **CSV** (`recruiter.csv`), **ATS JSON** blob with foreign field names (`ats.json`)
- **Unstructured:** **GitHub** profile JSON — repo languages become skills (`github.json`),
  free-text **recruiter notes** (`notes.txt`)

---

## Requirements

- **Java 21+** and **Maven 3.9+** (verified on OpenJDK 21).
- No network needed: the GitHub source uses a captured JSON payload for deterministic, offline runs.

## Build & test

```bash
mvn clean package          # compiles, runs 13 tests, builds an uber-jar
```

Produces `target/candidate-transformer.jar` (runnable with `java -jar`).

---

## Run — CLI (primary surface)

**Default canonical schema:**
```bash
java -jar target/candidate-transformer.jar transform --inputs samples/inputs
```

**Custom output config (the configurable-output twist):**
```bash
java -jar target/candidate-transformer.jar transform \
  --inputs samples/inputs \
  --config samples/configs/custom_minimal.json
```

**Write to a file / pick a default phone region:**
```bash
java -jar target/candidate-transformer.jar transform \
  --inputs samples/inputs --out out.json --region US
```

`--inputs` accepts individual files **or a directory** (expanded automatically). A missing or
malformed source is reported as a warning on stderr and **never crashes the run**.

### CLI options

| Flag | Meaning |
|------|---------|
| `--inputs <files-or-dir...>` | Input sources (required) |
| `--config <config.json>` | Custom output projection; omit for the default schema |
| `--out <file>` | Write JSON to a file instead of stdout |
| `--region <ISO2>` | Default region for phones without a country code (default `US`) |
| `--quiet` | Suppress the warnings summary |

---

## Run — minimal UI (optional)

A thin React UI (React via CDN — **no npm build**) served by an embedded JDK HTTP server:

```bash
java -jar target/candidate-transformer.jar serve --port 8080
# open http://localhost:8080
```

Paste/edit sources, optionally supply a custom config, click **Transform**, and view the canonical
profiles + warnings. Backed by `POST /api/transform`.

---

## Configurable output

A runtime config reshapes the output with **no code changes**:

- **Select** a subset of fields.
- **Remap** from a canonical path via `from` — supports indexes and `[]` wildcards:
  `emails[0]`, `skills[].name`, `location.country`. Output `path` may be **dotted** to nest (`contact.email`).
- **Per-field normalize:** `E164`, `canonical` (skills), `lower`, `upper`.
- **Toggle** `include_confidence` and `include_provenance`.
- **Missing-value policy** `on_missing`: `null` | `omit` | `error` (a `required` field that is missing always errors).

Example (`samples/configs/custom_minimal.json`):
```json
{
  "fields": [
    { "path": "full_name", "type": "string", "required": true },
    { "path": "primary_email", "from": "emails[0]", "type": "string", "required": true },
    { "path": "phone", "from": "phones[0]", "type": "string", "normalize": "E164" },
    { "path": "skills", "from": "skills[].name", "type": "string[]", "normalize": "canonical" }
  ],
  "include_confidence": true,
  "on_missing": "null"
}
```

The result is **validated against the requested schema** before being returned.

---

## Produced output (committed)

Generated from `samples/inputs/` (see [`samples/outputs/`](samples/outputs/)):

- `default_output.json` — full canonical schema
- `custom_minimal_output.json` — the minimal config above
- `custom_nested_output.json` — remapping, nested keys, provenance on, `on_missing: omit`

Regenerate them:
```bash
java -jar target/candidate-transformer.jar transform --inputs samples/inputs --out samples/outputs/default_output.json --quiet
java -jar target/candidate-transformer.jar transform --inputs samples/inputs --config samples/configs/custom_minimal.json --out samples/outputs/custom_minimal_output.json --quiet
java -jar target/candidate-transformer.jar transform --inputs samples/inputs --config samples/configs/custom_nested.json --out samples/outputs/custom_nested_output.json --quiet
```

The sample set deliberately includes `broken_ats.json` (truncated JSON) to demonstrate graceful
degradation, and a `Jane Doe` who appears in **all four** sources with conflicting values to
demonstrate dedup, conflict resolution, provenance and confidence.

---

## Tests

```bash
mvn test
```

13 tests covering: phone/date/country/skill normalization; cross-source merge with
provenance/confidence; **conflict resolution** (reliable source wins); **graceful degradation** on a
garbage source; **determinism** across input ordering; and projection edge cases
(`required`-missing → error, `on_missing` policies, nested output paths).

---

## Project layout

```
src/main/java/com/eightfold/transformer/
  model/      CanonicalProfile, ExtractedRecord, Skill, Provenance, SourceType, ...
  extract/    SourceDetector + CSV / ATS-JSON / GitHub / recruiter-notes extractors
  normalize/  Phone (E.164), Date (YYYY-MM), Country (ISO-2), Skill canonicalizer
  merge/      CandidateClusterer (union-find), ProfileMerger (+ Confidence)
  project/    OutputConfig, PathResolver, Projector, DefaultSchemaValidator
  pipeline/   Pipeline (orchestrator)
  cli/        Main (transform | serve)
  server/     WebServer (embedded HTTP) + resources/web/index.html (React UI)
src/main/resources/skills.json     # skill alias dictionary
samples/inputs, samples/configs, samples/outputs
docs/        DESIGN.md + one-pager HTML/PDF
```

## Design notes / trade-offs

- **Deterministic & explainable:** sorted clusters + stable tie-breaks → identical output for the
  same inputs in any order; every value carries provenance (`field → source → method`).
- **Robust:** extractors and the pipeline catch per-source failures and continue; unknowns become
  `null`, never fabricated.
- **Scale:** O(n) extraction/normalization and near-linear union-find clustering — comfortable on
  thousands of candidates; the engine is stateless and parallelizable per candidate.
- **Deliberately out of scope** (time-boxed): PDF/DOCX resume parsing, live GitHub API calls
  (captured JSON instead), and ML-based entity/skill resolution.

