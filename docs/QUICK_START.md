# QUICK START & SUMMARY

## What You've Got

A **production-ready Java transformer** that takes messy candidate data from **multiple sources simultaneously** and produces **one clean, deduplicated, traceable profile per candidate**.

```
Input: CSV + JSON + GitHub + Notes (conflicting Jane Dough / Jane Doe)
  ↓ [7-stage pipeline]
Output: 1 canonical profile with PROVENANCE + CONFIDENCE
```

---

## Run It

### 1. CLI (default schema)
```bash
java -jar target/candidate-transformer.jar transform --inputs samples/inputs
# → prints JSON to stdout (default schema with all fields)
```

### 2. CLI (custom config)
```bash
java -jar target/candidate-transformer.jar transform \
  --inputs samples/inputs \
  --config samples/configs/custom_minimal.json \
  --out out.json
# → custom-shaped output written to out.json
```

### 3. React UI
```bash
java -jar target/candidate-transformer.jar serve --port 8080
# open http://localhost:8080
# → paste sources in left panel, click Transform, see output on right
```

---

## UI Input → Output Flow (30-second summary)

```
[UI Left Panel]
1. Paste/edit sources (CSV, JSON, GitHub, notes.txt)
2. Pick phone region (default: US)
3. Optionally enable custom config + paste JSON
4. Click Transform

     ↓ [HTTP POST /api/transform → Java engine]

[Pipeline: 7 stages]
1. DETECT source type (by filename + sniff)
2. EXTRACT into normalized schema (fuzzy header matching)
3. NORMALIZE (E.164 phones, YYYY-MM dates, ISO-2 countries)
4. CLUSTER by email/phone/name (union-find dedup)
5. MERGE into CanonicalProfile + compute confidence + provenance
6. VALIDATE (canonical invariants: E.164, ISO-2, YYYY-MM, etc.)
7. PROJECT to requested shape (default or custom config)

     ↓ [HTTP response 200 + profiles JSON]

[UI Right Panel]
→ pretty-printed JSON with all profiles
→ warnings (if any sources failed)
```

---

## Documentation

| File | Content |
|------|---------|
| `docs/DESIGN.md` | High-level design (one-pager summary) |
| `docs/design_onepager.html` | HTML version of design (renders to PDF) |
| `docs/YourFullName_YourEmail_Eightfold.pdf` | Single-page PDF design doc *(rename before submitting)* |
| `docs/UI_AND_PIPELINE_FLOW.md` | **[THIS] Detailed walkthrough of UI, HTTP flow, and all 7 pipeline stages** |
| `README.md` | How to build, run, test; project structure |

---

## Test Results

✅ **13 tests passing** (100%)
- `NormalizerTest` (4): phone E.164, date YYYY-MM, country ISO-2, skill canonicalization
- `PipelineTest` (5): cross-source merge, conflict resolution, graceful degradation, determinism, custom config projection
- `ProjectorTest` (4): required field validation, missing-value policies, nested output paths

---

## Committed Outputs (in `samples/outputs/`)

- `default_output.json` — full canonical schema (all fields, provenance, confidence)
- `custom_minimal_output.json` — minimal custom config (name, email, phone, country, skills, confidence)
- `custom_nested_output.json` — nested paths, provenance on, `on_missing: omit`

Generated from `samples/inputs/`:
- `recruiter.csv` (structured)
- `ats.json` (structured, foreign field names)
- `github.json` (unstructured, repo languages)
- `notes.txt` (unstructured, free text)
- `broken_ats.json` (truncated JSON — gracefully degraded)

---

## Key Features Implemented

✅ **Structured sources** (CSV, ATS JSON)
✅ **Unstructured sources** (GitHub, recruiter notes)
✅ **Normalization** (E.164, YYYY-MM, ISO-2)
✅ **Dedup + merge** (union-find, fuzzy matching on name)
✅ **Confidence scoring** (noisy-OR, conflict penalties)
✅ **Full provenance** (every field traces to source + method)
✅ **Graceful degradation** (garbage source → warning, no crash)
✅ **Configurable output** (runtime config, no code changes)
✅ **Schema validation** (required fields, type checks, normalization)
✅ **Deterministic + explainable** (same inputs → identical output)
✅ **Tests** (13 tests, edge cases, cross-source merge)
✅ **CLI + React UI** (production-ready)

---

## Next Steps for Submission

1. **Rename the PDF:** `docs/YourFullName_YourEmail_Eightfold.pdf` → with your actual name + email
2. **Push to GitHub:** Create a public repo and `git push`
3. **Record demo video** (~2 min):
   - Show CLI: `transform --inputs samples/inputs`
   - Show UI: `serve --port 8080`, paste sources, click Transform, show default output
   - Show custom config output
   - Briefly explain one design decision (e.g., "We use noisy-OR confidence so multiple sources reinforce each other")
   - Mention one edge case handled (e.g., "Truncated JSON doesn't crash, just logged as a warning")

---

## File Structure

```
.
├── README.md                          ← how to build & run
├── pom.xml                            ← Maven dependencies + build
├── docs/
│   ├── DESIGN.md                      ← one-pager summary
│   ├── UI_AND_PIPELINE_FLOW.md        ← detailed flow explanation
│   ├── design_onepager.html           ← HTML version for PDF rendering
│   └── YourFullName_YourEmail_Eightfold.pdf    ← rename this
├── samples/
│   ├── inputs/
│   │   ├── recruiter.csv              ← structured CSV
│   │   ├── ats.json                   ← structured ATS JSON
│   │   ├── github.json                ← unstructured GitHub
│   │   ├── notes.txt                  ← unstructured recruiter notes
│   │   └── broken_ats.json            ← truncated (tests graceful degradation)
│   ├── configs/
│   │   ├── custom_minimal.json        ← minimal projection
│   │   └── custom_nested.json         ← nested paths, provenance
│   └── outputs/
│       ├── default_output.json        ← full canonical schema
│       ├── custom_minimal_output.json
│       └── custom_nested_output.json
├── src/main/java/com/eightfold/transformer/
│   ├── model/                         ← CanonicalProfile, ExtractedRecord, ...
│   ├── extract/                       ← CSV / ATS / GitHub / notes extractors
│   ├── normalize/                     ← Phone (E.164), Date, Country, Skill
│   ├── merge/                         ← CandidateClusterer, ProfileMerger, Confidence
│   ├── project/                       ← OutputConfig, PathResolver, Projector, Validator
│   ├── pipeline/                      ← Pipeline (orchestrator)
│   ├── cli/                           ← Main (CLI handler)
│   └── server/                        ← WebServer (embedded HTTP) + React UI
├── src/main/resources/
│   ├── skills.json                    ← skill alias dictionary
│   └── web/index.html                 ← React UI (via CDN)
└── src/test/java/com/eightfold/transformer/
    ├── normalize/NormalizerTest.java  ← phone, date, country, skill tests
    ├── pipeline/PipelineTest.java     ← end-to-end, merge, conflict, determinism
    └── project/ProjectorTest.java     ← projection, validation edge cases
```

---

## Architecture Strengths

| Aspect | Design |
|--------|--------|
| **Robustness** | Per-source extractors never throw; malformed input → warning + skip |
| **Clarity** | Full provenance recorded; every value traces to source + derivation method |
| **Flexibility** | Config-driven output; engine never changes; projection layer decoupled |
| **Quality** | 13 passing tests; realistic edge cases (broken JSON, conflicts, name-only records) |
| **Honesty** | Unknown values → `null`, never invented; conflicts resolved by reliability + agreement |
| **Scale** | O(n) extraction, union-find clustering; stateless engine; parallelizable per candidate |

---

## Commands Reference

```bash
# Build
mvn clean package

# Test
mvn test

# Run CLI (default)
java -jar target/candidate-transformer.jar transform --inputs samples/inputs

# Run CLI (custom config)
java -jar target/candidate-transformer.jar transform \
  --inputs samples/inputs \
  --config samples/configs/custom_minimal.json \
  --out out.json \
  --region US

# Run UI
java -jar target/candidate-transformer.jar serve --port 8080

# Help
java -jar target/candidate-transformer.jar --help
```

---

**Everything is built, tested, and ready to submit!** 🎉

