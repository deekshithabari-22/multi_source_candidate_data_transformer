# Multi-Source Candidate Data Transformer — Technical Design (One-Pager)

**Goal:** turn messy, conflicting, multi-source candidate data into **one trustworthy
canonical profile** per person — normalized, deduplicated, fully traceable, and reshapeable
at runtime. Guiding principle: *wrong-but-confident is worse than honestly-empty*, so unknown
values become `null`, never invented.

## Pipeline

```
detect → extract → normalize → cluster(dedup) → merge(+confidence) → validate → project
```

1. **detect** — infer each source's type from filename + a content sniff (`SourceDetector`).
2. **extract** — a `SourceExtractor` per type maps foreign shapes onto a per-source
   `ExtractedRecord`. **Structured:** Recruiter **CSV**, **ATS JSON** (foreign field names).
   **Unstructured:** **GitHub** profile JSON (repo languages → skills), free-text **recruiter notes**.
   Extractors never throw — a garbage source yields an empty list.
3. **normalize** — phones→**E.164** (libphonenumber), dates→**YYYY-MM**, country→**ISO-3166 alpha-2**,
   emails lower-cased/validated. Anything unparseable → `null`.
4. **cluster** — union-find dedup. **Strong keys first** (email, phone); name is a **weak key**
   used only to attach a name-only record (e.g. GitHub) to a *single* unambiguous strong cluster.
5. **merge + confidence** — fold a cluster into one `CanonicalProfile` with provenance.
6. **validate** — assert canonical invariants (E.164, ISO-2, YYYY-MM, confidence∈[0,1]) before return.
7. **project** — a config-driven projection layer renders the requested output shape.

## Canonical schema & normalized formats

`candidate_id, full_name, emails[], phones[] (E.164), location{city,region,country=ISO-2},
links{linkedin,github,portfolio,other}, headline?, years_experience?, skills[{name,confidence,sources[]}],
experience[{company,title,start,end (YYYY-MM),summary}], education[{institution,degree,field,end_year}],
provenance[{field,source,method}], overall_confidence`.
Skills are **canonicalized** via an alias dictionary (`js→JavaScript`, `aws→Amazon Web Services`);
unknown skills are kept honestly (Title-Cased, `known=false`, slightly discounted).

## Merge / conflict-resolution & confidence

- **Match keys:** email → phone → (weak) name.
- **Single-valued fields:** group candidate values, score each group with **noisy-OR** over its
  sources' reliabilities `c = 1 − Π(1 − wᵢ)` (agreement reinforces), pick the top group;
  deterministic tie-break by (score, best single-source reliability, source order, value).
  A conflict applies a small penalty. Source reliability: `ATS 0.90 > CSV 0.85 > GitHub 0.80 > notes 0.50`.
  → low-trust free text **fills gaps** instead of overriding structured data.
- **List fields** (emails/phones/skills): unioned; skill confidence = noisy-OR of its sources.
- **years_experience:** explicit value from the most reliable source, else derived from the
  dated experience span (lower confidence).
- **overall_confidence:** mean of contributing field confidences. **provenance** records
  `field → source → method` (`agreement | highest_reliability | union | canonicalized_union | …`).

## Configurable output (projection + validation)

The engine never changes — only a runtime `OutputConfig` does. It can **select** a subset of
fields, **remap** from a canonical path (`from: "emails[0]"`, `"skills[].name"` with `[]` wildcards
and nested dotted output keys), apply **per-field normalize** (`E164`, `canonical`, `lower/upper`),
**toggle** `include_confidence` / `include_provenance`, and set the missing-value policy
`on_missing: null | omit | error`. Projection reads the canonical record through a `PathResolver`,
coerces/validates declared types, and **validates** the result before returning (required-missing → error).

## Edge cases (handled) & deliberate scope cuts

- **Malformed source** (truncated JSON) → warning + skipped, run continues. *(sample: `broken_ats.json`)*
- **Conflicting values** (notes "Janie" vs ATS "Jane") → reliability + agreement picks the winner, recorded in provenance.
- **Invalid email-only CSV row / unparseable phone** → value dropped to `null`; record with no
  remaining signal is discarded (no ghost profiles).
- **Same person, different keys** (GitHub has only a name) → attached to the unique strong cluster; ambiguous names stay separate.
- **Unknown skill / country / date** → kept honestly or nulled, never fabricated.
- **Determinism:** any input ordering → identical output (sorted clusters, stable tie-breaks).

**Left out under time pressure (clearly):** PDF/DOCX resume parsing & live GitHub HTTP calls
(captured JSON used instead — deterministic/offline); ML-based entity resolution & embedding-based
skill matching (dictionary + union-find instead); per-locale phone defaults beyond a configurable region.

