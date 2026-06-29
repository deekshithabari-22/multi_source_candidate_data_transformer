# UI Interaction & Pipeline Flow — Detailed Walkthrough

## Part 1: How to Give Inputs in the UI

### Starting the UI

```bash
java -jar target/candidate-transformer.jar serve --port 8080
# open http://localhost:8080
```

The browser opens to a **React single-page app** served by an embedded JDK HTTP server on `localhost:8080`.

### The UI Layout (left column = inputs, right column = output)

```
┌─────────────────────────────────────────────────────────────────────┐
│ Multi-Source Candidate Data Transformer                             │
│ Feed messy sources in, get one canonical profile out...             │
└─────────────────────────────────────────────────────────────────────┘
┌──────────────────────────────┬──────────────────────────────────────┐
│      SOURCES (left)          │      OUTPUT (right)                  │
│  ┌────────────────────────┐  │  ┌──────────────────────────────┐   │
│  │ Sources:               │  │  │ Output                       │   │
│  │ structured +           │  │  │ [default schema]             │   │
│  │ unstructured           │  │  │                              │   │
│  │                        │  │  │ ┌─────────────────────────┐  │   │
│  │ [input card 1]         │  │  │ │ {                       │  │   │
│  │ Name: recruiter.csv    │  │  │ │   "candidate_id": "...", │  │   │
│  │ ┌──────────────────┐   │  │  │ │   "full_name": "Jane", │  │   │
│  │ │ name,email,phone │   │  │  │ │   "emails": [...],     │  │   │
│  │ │ Jane Doe,j@x.com │   │  │  │ │   "skills": [...]      │  │   │
│  │ │ ...              │   │  │  │ │ }                       │  │   │
│  │ └──────────────────┘   │  │  │ └─────────────────────────┘  │   │
│  │ [remove]               │  │  │                              │   │
│  │                        │  │  │                              │   │
│  │ [input card 2]         │  │  │                              │   │
│  │ Name: ats.json         │  │  │                              │   │
│  │ ┌──────────────────┐   │  │  │                              │   │
│  │ │ {                │   │  │  │                              │   │
│  │ │   "display_name" │   │  │  │                              │   │
│  │ │   ...            │   │  │  │                              │   │
│  │ └──────────────────┘   │  │  │                              │   │
│  │ [remove]               │  │  │                              │   │
│  │                        │  │  │                              │   │
│  │ [+ add source]         │  │  │                              │   │
│  │ phone region: [US]     │  │  │                              │   │
│  └────────────────────────┘  │  └──────────────────────────────┘   │
│  ┌────────────────────────┐  │                                     │
│  │ ☐ custom output config │  │                                     │
│  │ [Transform]            │  │                                     │
│  └────────────────────────┘  │                                     │
└──────────────────────────────┴──────────────────────────────────────┘
```

### Step-by-step: Providing Input

**1. Pre-loaded sample sources** (or add your own)
The UI comes with 4 sample sources already populated:
   - `recruiter.csv` — structured CSV with name, email, phone, company, title
   - `ats.json` — structured ATS JSON with semi-standardized field names
   - `github.json` — unstructured GitHub profile (name, bio, repos with languages)
   - `notes.txt` — unstructured free-text recruiter notes

Each appears as a **card** with:
   - **Name field** (e.g., `recruiter.csv`) — identifies the source for `detect` stage
   - **Content textarea** — the raw bytes of that source (manually editable in the UI)
   - **Remove button** — delete this source from the input set

**2. Edit or paste a source**
Click in a textarea and modify the content. For example:

```json
{
  "display_name": "Jane Doe",
  "contact": { "email_address": "jane.doe@example.com" },
  "current_employer": "Acme Corp",
  "competencies": ["js", "aws"]
}
```

The UI doesn't validate JSON/CSV until you click **Transform** — formatting errors are caught and reported.

**3. Add more sources**
Click **+ add source** to create a new empty input card. Give it a name and paste content.

**4. Set the phone region** (optional)
The **phone region** dropdown defaults to `US`. Set it to `IN` (India), `GB` (UK), etc. if your candidates are in a different country. This is used by the `PhoneNormalizer` as the default region for parsing numbers that don't have a country code prefix.

**5. Choose output shape** (optional)
Toggle **☐ custom output config** to enable a custom projection. A **JSON config editor** appears:

```json
{
  "fields": [
    { "path": "full_name", "type": "string", "required": true },
    { "path": "primary_email", "from": "emails[0]", "type": "string", "required": true },
    { "path": "phone", "from": "phones[0]", "type": "string", "normalize": "E164" }
  ],
  "include_confidence": true,
  "on_missing": "null"
}
```

If the config is invalid JSON, the **Transform** button will report the syntax error. If the config is valid but the projection fails (e.g., a `required` field is missing), an error is shown on the right.

**6. Click Transform**
The right panel shows a **Loading…** state, then the results appear as pretty-printed JSON.

---

## Part 2: How Output is Returned

### The HTTP Request-Response Flow

When you click **Transform**, this JavaScript fires:

```javascript
const body = {
  inputs: [
    { name: "recruiter.csv", content: "name,email,...\nJane Doe,jane@x.com,..." },
    { name: "ats.json", content: "{\"display_name\":\"Jane Doe\",...}" },
    ...
  ],
  region: "US",   // phone region
  config: {...}   // optional custom output config
};

fetch("/api/transform", {
  method: "POST",
  headers: { "Content-Type": "application/json" },
  body: JSON.stringify(body)
}).then(res => res.json()).then(data => {
  // data.profiles = [{ candidate_id, full_name, emails, ... }, ...]
  // data.warnings = [{ source, message }, ...]
  setResult(data);
})
```

The Java backend receives this POST at `/api/transform` (handled by `WebServer.handleTransform`):

```java
private void handleTransform(HttpExchange ex) {
  JsonNode body = mapper.readTree(ex.getRequestBody());
  
  List<Pipeline.Input> inputs = new ArrayList<>();
  // Extract the "inputs" array: [{ name, content }, ...]
  for (JsonNode in : body.get("inputs")) {
    inputs.add(new Pipeline.Input(
      in.path("name").asText(),
      in.path("content").asText().getBytes(UTF_8)
    ));
  }
  
  String region = body.path("region").asText("US");
  Pipeline pipeline = new Pipeline(region);
  Pipeline.Result result = pipeline.run(inputs);  // <-- THE ENGINE
  
  // If a custom config is provided, project to that shape:
  List<ObjectNode> profiles;
  if (body.has("config") && !body.get("config").isNull()) {
    OutputConfig cfg = mapper.treeToValue(body.get("config"), OutputConfig.class);
    profiles = pipeline.project(result.profiles(), cfg);
  } else {
    profiles = pipeline.projectDefault(result.profiles());
  }
  
  // Return the profiles + any warnings that occurred
  ObjectNode response = mapper.createObjectNode();
  response.set("profiles", mapper.valueToTree(profiles));
  response.set("warnings", mapper.valueToTree(result.warnings()));
  
  send(ex, 200, mapper.writeValueAsString(response));
}
```

### The Response Payload

The backend sends back a JSON object:

```json
{
  "profiles": [
    {
      "candidate_id": "cand_7f31efbc88e2",
      "full_name": "Jane Doe",
      "emails": ["jane.doe@example.com"],
      "phones": ["+14155552671"],
      "location": { "city": "San Francisco", "region": "CA", "country": "US" },
      "links": { "linkedin": null, "github": "https://github.com/janedoe", ... },
      "headline": "Staff Engineer at Acme Corp",
      "years_experience": 9.0,
      "skills": [
        { "name": "Amazon Web Services", "confidence": 0.9, "sources": ["ats_json"] },
        { "name": "JavaScript", "confidence": 0.9, "sources": ["ats_json"] },
        ...
      ],
      "experience": [
        { "company": "Acme Corp", "title": "Staff Engineer", "start": "2021-03" },
        ...
      ],
      "education": [
        { "institution": "UC Berkeley", "degree": "BS", "field": "Computer Science", "endYear": 2017 }
      ],
      "provenance": [
        { "field": "full_name", "source": "ats_json", "method": "agreement" },
        { "field": "emails[0]", "source": "ats_json", "method": "union" },
        ...
      ],
      "overall_confidence": 0.751
    },
    ...
  ],
  "warnings": [
    { "source": "broken_ats.json", "message": "no usable records extracted (empty/garbage/unrecognized)" }
  ]
}
```

The **React UI** receives this and:
- Displays `profiles` as a pretty-printed JSON in the **Output panel** on the right
- If `warnings.length > 0`, shows them in a yellow box above the output

### Error Handling

If something goes wrong during projection (e.g., a `required` field is missing and `on_missing: error`):

```json
{
  "error": "Required field 'full_name' is missing"
}
```

The UI catches this and displays it as a red error message instead of the output.

---

## Part 3: Internal High-Level Pipeline Process

When `pipeline.run(inputs)` is called, the engine performs a **7-stage transformation**:

```
┌──────────┐    ┌─────────┐    ┌──────────┐    ┌─────────┐    ┌──────┐
│  DETECT  │ -> │ EXTRACT │ -> │NORMALIZE │ -> │CLUSTER  │ -> │MERGE │
│          │    │         │    │          │    │(dedup)  │    │      │
└──────────┘    └─────────┘    └──────────┘    └─────────┘    └──────┘
                                                                   |
                                                                   v
┌──────────────────────────────────────────────────────────┐    ┌────────────┐
│Enter: List<Pipeline.Input> = [input1, input2, ...]     │    │ VALIDATE   │
│       ~ raw bytes of each source                        │    │ (canonical │
│       at this stage, no structure known yet             │    │  invariants│
└──────────────────────────────────────────────────────────┘    └────────────┘
     |                                                               |
     v                                                               v
     
     INPUT: "recruiter.csv"                           OUTPUT: List<CanonicalProfile>
     bytes: name,email,phone,...                       ┌──────────────────────────┐
            Jane Doe,jane@x.com,415...                 │ CanonicalProfile:        │
                                                       │  - candidate_id          │
     INPUT: "ats.json"                                 │  - full_name             │
     bytes: {"display_name":"Jane Doe",...}            │  - emails[] (E.164)      │
                                                       │  - phones[] (E.164)      │
     INPUT: "github.json"                              │  - location (ISO-2)      │
     bytes: {"login":"janedoe","name":"Jane"...}       │  - skills[]              │
                                                       │  - experience[]          │
     INPUT: "notes.txt"                                │  - education[]           │
     bytes: Jane Doe\n9 years\njane@x.com              │  - provenance[]          │
                                                       │  - overall_confidence    │
                                                       └──────────────────────────┘
```

### Stage 1: DETECT

**Goal:** Figure out what type of source each file is.

```java
// SourceDetector.detect(fileName, content)
SourceType type = SourceDetector.detect("recruiter.csv", rawBytes);
// Returns: SourceType.RECRUITER_CSV
```

**Logic:**
1. Check the filename (cheap hint):
   - `*.csv` → probably `RECRUITER_CSV`
   - `*github*` → probably `GITHUB`
   - `*notes*` → probably `RECRUITER_NOTES`
2. Sniff the first 2KB of content:
   - Looks like JSON (starts with `{` or `[`)? Check if it has `html_url` → `GITHUB`, else `ATS_JSON`
   - Looks like CSV (has commas + newlines)? → `RECRUITER_CSV`
   - Plain text? → `RECRUITER_NOTES`
3. Default: `RECRUITER_NOTES` (safest)

**Output:** Each `Input` is tagged with a `SourceType`.

---

### Stage 2: EXTRACT

**Goal:** Parse each source into a standardized `ExtractedRecord` (with fields like `fullName`, `emails`, `skills`, etc., but not yet normalized).

For each detected source type, call the appropriate extractor:

#### **RECRUITER_CSV Extractor**
```
Input bytes: "name,email,phone,current_company,title\n
              Jane Doe,jane.doe@example.com,(415) 555-2671,Acme Corp,Senior Backend Engineer"

↓ (CSV parser with fuzzy header matching)

ExtractedRecord:
  source: RECRUITER_CSV
  fullName: "Jane Doe"
  emails: ["jane.doe@example.com"]
  phones: ["(415) 555-2671"]  ← NOT YET E.164
  experience: [{ company: "Acme Corp", title: "Senior Backend Engineer" }]
```

Header matching is **fuzzy** (case/space/underscore-insensitive):
- Matches `name`, `full_name`, `candidate` to the same field
- Matches `email` or `email_address` to emails
- Matches `phone`, `mobile`, `phone_number` to phones

#### **ATS_JSON Extractor**
```
Input bytes: {
  "display_name": "Jane Doe",
  "contact": { "email_address": "jane.doe@example.com", "mobile": "415-555-2671" },
  "current_employer": "Acme Corp",
  "job_title": "Staff Engineer",
  "location": { "city": "San Francisco", "state": "CA", "country": "United States" },
  "competencies": ["js", "reactjs", "aws"],
  "work_history": [ { "org": "Globex", "role": "Engineer", "from": "March 2018", "to": "Feb 2021" } ]
}

↓ (field mapping: display_name → fullName, contact.email_address → emails, etc.)

ExtractedRecord:
  source: ATS_JSON
  fullName: "Jane Doe"
  emails: ["jane.doe@example.com"]
  phones: ["415-555-2671"]
  city: "San Francisco"
  region: "CA"
  country: "United States"  ← NOT YET ISO-2
  skills: ["js", "reactjs", "aws"]  ← NOT YET CANONICALIZED
  experience: [
    { company: "Globex", title: "Engineer", start: "March 2018", end: "Feb 2021" }
  ]
```

The ATS extractor is **forgiving** — it looks for common field name variants and maps them.

#### **GitHub JSON Extractor**
```
Input bytes: {
  "login": "janedoe",
  "name": "Jane Doe",
  "bio": "Distributed systems & platform engineering",
  "html_url": "https://github.com/janedoe",
  "location": "San Francisco, USA",
  "repos": [
    { "name": "raft-kv", "language": "Go" },
    { "name": "web-ui", "language": "TypeScript" },
    ...
  ]
}

↓ (extract name, bio → headline, github URL, and collect repo languages as skills)

ExtractedRecord:
  source: GITHUB
  fullName: "Jane Doe"
  headline: "Distributed systems & platform engineering"
  github: "https://github.com/janedoe"
  city: "San Francisco"
  country: "USA"
  skills: ["Go", "TypeScript"]  ← repo languages
```

#### **Recruiter Notes Extractor**
```
Input bytes: "Jane Doe
              Spoke with candidate on Tuesday. Around 9 years experience.
              Reachable at jane.doe@example.com or (415) 555-2671.
              Strong in: Java, Kafka, Postgres, system design."

↓ (regex: extract name from first line, find emails/phones, parse years, extract skills)

ExtractedRecord:
  source: RECRUITER_NOTES
  fullName: "Jane Doe"
  emails: ["jane.doe@example.com"]
  phones: ["(415) 555-2671"]
  yearsExperience: 9.0
  skills: ["Java", "Kafka", "Postgres", "system design"]
```

**Key principle:** Extractors **never throw**. A malformed CSV row or truncated JSON just yields fewer records, with a warning logged but the run continuing.

**Output:** A list of `ExtractedRecord` objects, each with its source tagged.

---

### Stage 3: NORMALIZE

**Goal:** Standardize formats — E.164 phones, YYYY-MM dates, ISO-3166 countries, valid emails.

For each `ExtractedRecord`, apply:

```java
normalizer.normalize(record)
```

**What happens:**

1. **Phones:**
   - Input: `"(415) 555-2671"`, `"+44 20 7946 0958"`, `"garbage"`
   - → E.164 output: `"+14155552671"`, `"+442079460958"`, `null`
   - Uses **libphonenumber** (Google's) with the configured default region (e.g., `US`)

2. **Dates:**
   - Input: `"2021-03"`, `"03/2021"`, `"March 2021"`, `"present"`
   - → YYYY-MM output: `"2021-03"`, `"2021-03"`, `"2021-03"`, `null`
   - Regex patterns for common formats; unparseable → `null`

3. **Countries:**
   - Input: `"United States"`, `"USA"`, `"US"`, `"India"`, `"Atlantis"`
   - → ISO-3166 alpha-2 output: `"US"`, `"US"`, `"US"`, `"IN"`, `null`
   - Locale-based lookup + keyword aliases (e.g., `us→US`, `uk→GB`)

4. **Emails:**
   - Input: `"jane@x.com"`, `"JANE@X.COM"`, `"invalid"`
   - → lowercase valid output: `"jane@x.com"`, `"jane@x.com"`, `null`

5. **Lists (deduped):**
   - Input: emails `["a@x.com", "A@X.COM", "b@x.com"]` (from multiple sources)
   - → output: `["a@x.com", "b@x.com"]` (deduplicated)

**Key principle:** Anything that cannot be normalized becomes `null`, **never invented**. No guessing, no fabrication.

**Output:** Normalized `ExtractedRecord` objects. Any record that loses all signal (e.g., only had an invalid email) is dropped.

---

### Stage 4: CLUSTER (DEDUP)

**Goal:** Group records that refer to the **same person**.

```java
List<List<ExtractedRecord>> clusters = clusterer.cluster(records);
// clusters = [
//   [record_from_csv, record_from_ats, record_from_notes],  // all Jane Doe
//   [record_from_csv],  // solo Bob Smith
//   ...
// ]
```

**Matching strategy (union-find):**

1. **Strong keys first** (exact, reliable):
   - If two records share an email → link them
   - If two records share a phone → link them

2. **Name as a weak key** (careful, ambiguous):
   - If TWO records have ONLY a name (no email/phone), and the name matches a **single unique strong cluster** → attach to that cluster
   - Example: Jane's GitHub profile (name only) matches Jane in the ATS (email+phone) and CSV (email+phone) cluster, so the three merge
   - Counter-example: Two different "John Smith"s each with a unique email → stay separate (name is too weak to merge them)

3. **Transitivity:**
   - If A links to B (via email) and B links to C (via phone), then A, B, C all merge into one cluster

**Output:** A list of clusters, each cluster a list of `ExtractedRecord`s referring to the same candidate.

Example for Jane:
```
cluster[0] = [
  ExtractedRecord { source: RECRUITER_CSV, fullName: "Jane Doe", emails: ["jane.doe@example.com"], ... },
  ExtractedRecord { source: ATS_JSON, fullName: "Jane Doe", emails: ["jane.doe@example.com"], ..., skills: ["js", "aws"] },
  ExtractedRecord { source: RECRUITER_NOTES, fullName: "Jane Doe", emails: ["jane.doe@example.com"], yearsExperience: 9.0, skills: ["Java", ...] },
  ExtractedRecord { source: GITHUB, fullName: "Jane Doe", emails: [], phones: [], skills: ["Go", "TypeScript"], github: "..." }  // linked by name
]
```

---

### Stage 5: MERGE (+ Confidence)

**Goal:** Fold each cluster into **ONE canonical profile** with **provenance + confidence**.

For each cluster, merge the records:

```java
CanonicalProfile merged = merger.merge(cluster);
```

#### **5a. Full name (single-valued field)**

All records contribute a candidate value:
- ATS_JSON says: `"Jane Doe"`
- RECRUITER_CSV says: `"Jane Doe"`
- RECRUITER_NOTES says: `"Jane Doe"`
- GITHUB says: `"Jane Doe"`

They all agree → **confid = noisy-OR([0.90, 0.85, 0.50, 0.80]) = high**.

If they **conflict** (e.g., one says `"Jane Dough"`):
- Group by value: `{"Jane Doe": [ATS, CSV, NOTES, GITHUB], "Jane Dough": [OTHER]}`
- Score each group: `"Jane Doe"` wins because 4 sources agree (higher noisy-OR)
- Apply a **conflict penalty**: final confidence = 0.8 * 0.85 (multi-source good, but conflict is a slight concern)
- **Provenance:** `{ field: "full_name", source: "ats_json", method: "highest_reliability" }` (ATS won)

#### **5b. Location (sub-fields: city, region, country)**

Merge each independently:
- ATS: city=`"San Francisco"`, region=`"CA"`, country=`"United States"` (→ normalized to `"US"`)
- GITHUB: city=`"San Francisco"`, country=`"USA"` (→ normalized to `"US"`)
- NOTES: (none)

Per-field resolution:
- **city:** ATS and GITHUB both say `"San Francisco"` → agreement, high confidence
- **region:** ATS says `"CA"`, GITHUB says nothing → ATS wins (single source, but no conflict)
- **country:** ATS and GITHUB both say `"US"` → agreement, high confidence

#### **5c. Emails / Phones (list fields — union)**

All values are **unioned** across sources:
- ATS: `["jane.doe@example.com"]`
- CSV: `["jane.doe@example.com"]`
- NOTES: `["jane.doe@example.com"]`

Result: `emails = ["jane.doe@example.com"]` (deduplicated). **Provenance** records each email index:
```json
{ "field": "emails[0]", "source": "ats_json", "method": "union" }
```

#### **5d. Skills (list, canonicalized, confidence)**

Raw skill tokens from all sources:
- ATS: `["js", "reactjs", "aws", "Kubernetes", "system design"]`
- GITHUB: `["Go", "TypeScript", "Python"]`
- NOTES: `["Java", "Kafka", "Postgres", "system design"]`

Per skill:
1. **Canonicalize** via dictionary:
   - `"js"` → `"JavaScript"` (known)
   - `"aws"` → `"Amazon Web Services"` (known)
   - `"Kubernetes"` → `"Kubernetes"` (known)
   - `"Java"` → `"Java"` (known)
   - `"Go"` → `"Go"` (known)
   - `"system design"` → `"System Design"` (unknown but plausible, kept honestly)

2. **Aggregate confidence** using **noisy-OR** of source reliabilities:
   - **"Amazon Web Services"**: sources = `[ATS (0.90)]` → confid = 0.90
   - **"JavaScript"**: sources = `[ATS (0.90)]` → confid = 0.90
   - **"System Design"**: sources = `[ATS (0.90), NOTES (0.50)]` → confid = noisy-OR([0.90, 0.50]) = 0.95 * 0.95 (but agreement across 2 sources → slight boost to 0.808]
   - **"Go"**: sources = `[GITHUB (0.80)]` → confid = 0.80
   - **"Java"**: sources = `[NOTES (0.50)]` → confid = 0.50

**Outcome:**
```json
"skills": [
  { "name": "Amazon Web Services", "confidence": 0.9, "sources": ["ats_json"] },
  { "name": "JavaScript", "confidence": 0.9, "sources": ["ats_json"] },
  { "name": "System Design", "confidence": 0.808, "sources": ["ats_json", "recruiter_notes"] },
  { "name": "Go", "confidence": 0.8, "sources": ["github"] },
  { "name": "Java", "confidence": 0.5, "sources": ["recruiter_notes"] },
  ...
]
```

**Provenance example:**
```json
{ "field": "skills[2].name", "source": "ats_json+recruiter_notes", "method": "canonicalized_union" }
```

#### **5e. Experience / Education (dedup + merge)**

Group by key (`company|title` for experience, `institution|degree` for education), then merge conflicting details:
- If ATS says start=`2021-03` and NOTES says start=`2021`, use ATS (higher reliability)
- If one source has a summary and another doesn't, use the one that has it

#### **5f. Overall Confidence**

Average over all contributing field confidences:
```
overall_confidence = mean([0.9, 0.85, 0.808, 0.8, 0.751, ...])
```

Ranges [0, 1], with 1 = "we're very sure" and 0 = "we don't know anything".

#### **5g. Candidate ID**

Deterministic hash-based identifier:
- Prefer: `"cand_" + sha1(primary_email).substring(0,12)`
- Else: `"cand_" + sha1(name).substring(0,12)`
- Fallback: `"cand_" + sha1(phone).substring(0,12)`

Example: `cand_7f31efbc88e2`

**Output:** One `CanonicalProfile` per cluster, with all fields, provenance, and confidence populated.

---

### Stage 6: VALIDATE

**Goal:** Assert all canonical invariants before returning.

Checks:
- Each email in `emails[]` matches the email regex
- Each phone in `phones[]` matches the E.164 pattern (`^\+[1-9]\d{1,14}$`)
- `location.country` is a valid ISO-2 code
- Each `start`/`end` date in experience/education is YYYY-MM format
- Each skill's `confidence` is in [0, 1]
- `overall_confidence` is in [0, 1]

If any check fails, the profile is **NOT returned** to the user; instead, a validation error is logged. (In the current implementation, validation errors go to warnings on stderr but the profile still returns — you may want stricter behavior.)

**Output:** Validated `CanonicalProfile` objects, ready to be projected or returned as-is.

---

### Stage 7: PROJECT (+ OUTPUT shape)

**Goal:** Transform the canonical record into the requested output shape (default or custom config).

#### **Default Schema**
If no config is provided, return the `CanonicalProfile` as-is (pretty-printed JSON).

#### **Custom Config**

A config like:
```json
{
  "fields": [
    { "path": "full_name", "type": "string", "required": true },
    { "path": "primary_email", "from": "emails[0]", "type": "string", "required": true },
    { "path": "contact.phone", "from": "phones[0]", "type": "string", "normalize": "E164" },
    { "path": "skills_list", "from": "skills[].name", "type": "string[]", "normalize": "canonical" }
  ],
  "include_confidence": true,
  "include_provenance": false,
  "on_missing": "null"
}
```

For each field:

1. **PathResolver** reads from the canonical record:
   - `path: "full_name"` → reads `profile.full_name` directly
   - `path: "emails[0]"` → reads `profile.emails[0]` (first email)
   - `path: "skills[].name"` → reads `profile.skills[].name` (array of all skill names)

2. **Normalize** the value (if specified):
   - `normalize: "E164"` on a string → tries to re-normalize the phone
   - `normalize: "canonical"` on a string → looks up skills again
   - `normalize: "lower"` / `"upper"` → case conversion

3. **Type validation:**
   - `type: "string"` expects a scalar string
   - `type: "string[]"` expects an array of strings
   - Mismatches throw errors

4. **Handle missing values:**
   - If value is `null` or missing:
     - **`required: true`** → throw error **("Required field 'primary_email' is missing")**
     - **`on_missing: "null"`** → emit `null`
     - **`on_missing: "omit"`** → skip the field (don't include in output)
     - **`on_missing: "error"`** → throw error

5. **Nested output path:**
   - `path: "contact.phone"` → creates a nested output object: `{ contact: { phone: "+14155552671" } }`

**Example output (custom minimal):**
```json
[
  {
    "full_name": "Jane Doe",
    "primary_email": "jane.doe@example.com",
    "contact": { "phone": "+14155552671" },
    "skills_list": ["JavaScript", "Amazon Web Services", "Kubernetes", "React", ...],
    "overall_confidence": 0.773
  }
]
```

**Output:** The projected, validated JSON is sent back to the React UI.

---

## Summary Diagram

```
User clicks Transform
         ↓
┌─────────────────────────┐
│ HTTP POST /api/transform │
│ { inputs, region, config}│
└────────────┬────────────┘
             ↓
       ┌─────────────────┐
       │ Java WebServer  │
       └────────┬────────┘
                ↓
        ┌──────────────┐
        │ Pipeline.run │
        └────────┬─────┘
                 ↓
    ┌────────────────────────────────────────┐
    │ 1. DETECT: guess SourceType per input  │
    ├────────────────────────────────────────┤
    │ 2. EXTRACT: parse into ExtractedRecord │
    ├────────────────────────────────────────┤
    │ 3. NORMALIZE: E.164, YYYY-MM, ISO-2    │
    ├────────────────────────────────────────┤
    │ 4. CLUSTER: union-find dedup by email/ │
    │             phone/name                 │
    ├────────────────────────────────────────┤
    │ 5. MERGE: fold cluster → CanonicalProf │
    │           compute confidence,          │
    │           provenance                   │
    ├────────────────────────────────────────┤
    │ 6. VALIDATE: check invariants          │
    ├────────────────────────────────────────┤
    │ 7. PROJECT: shape to requested schema  │
    └────────────┬───────────────────────────┘
                 ↓
        ┌────────────────────┐
        │ Return JSON        │
        │ { profiles, warns} │
        └────────┬───────────┘
                 ↓
  ┌──────────────────────────┐
  │ HTTP Response (200/400)  │
  └────────┬─────────────────┘
           ↓
   ┌───────────────────────┐
   │ React UI renders JSON │
   │ in right panel        │
   └───────────────────────┘
```

---

## Key Design Principles

1. **Deterministic:** Same inputs (any order) → identical output
   - Sorted clusters, stable tie-breaks, hash-based IDs
2. **Robust:** A garbage source → warning + continue
   - No crash, no ghost profiles, errors logged but non-fatal
3. **Explainable:** Every value traceable to a source and method
   - Full provenance recorded
4. **Honest:** Unknown values → `null`, never invented
   - Better to be empty than wrong-but-confident
5. **Flexible:** Custom configs reshape output at runtime, no code changes
   - Projection layer keeps engine clean and decoupled

