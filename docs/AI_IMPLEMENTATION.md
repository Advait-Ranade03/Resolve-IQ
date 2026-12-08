# AI implementation

Three principles shape everything here:

1. **The model suggests, people decide.** Suggestions are stored in their own table. Only an explicit decision changes a ticket.
2. **The model is optional.** Every AI feature has a fallback that works without it.
3. **Model output is untrusted input.** It is parsed, validated and filtered like anything else from outside.

## From ticket to suggestion

```mermaid
flowchart TD
    A[Ticket created] --> B["Analysis stored as PENDING"]
    B --> C["Worker claims it after commit"]
    C --> D["PromptSanitizer<br/>removes personal data and secrets"]
    D --> E{"Circuit breaker closed?"}
    E -- no --> R
    E -- yes --> F["Ollama, with time limit"]
    F --> G{"Output valid?"}
    G -- yes --> H["CommandSafetyFilter"]
    G -- "no, once more" --> F
    G -- "still no" --> R["Rule-based engine"]
    F -- "timeout or error" --> R
    H --> S["COMPLETED"]
    R --> T["FALLBACK"]
    S --> U{"Engineer"}
    T --> U
    U -- accept --> V["Applied to the ticket"]
    U -- edit --> W["Edited version applied"]
    U -- reject --> X["Ticket unchanged"]
    V --> Y["Decision recorded for analytics"]
    W --> Y
    X --> Y
```

A triage contains category, priority, severity, team, keywords, summary, steps and a confidence. A resolution contains causes, steps, a draft resolution, reasoning and sources. Accepting a resolution only pre-fills the resolution notes; the engineer still resolves the ticket.

## Providers

`AiProvider` is a strategy interface with three operations: `triage`, `resolve` and `answer`.

| `AI_PROVIDER` | Implementation | Behaviour |
|---|---|---|
| `ollama` | `OllamaAiProvider` | Local model through Spring AI. Data stays on your own machines. |
| `rule-based` | `RuleBasedAiProvider` | Keywords and quotations. Deterministic, and also the fallback for every other provider. |

To add a provider, implement `AiProvider` as a Spring bean and set `AI_PROVIDER` to its `name()`. `AiProviderFactory` finds it by itself.

The interface always shows which engine produced a suggestion, so nobody mistakes the rule-based engine for a language model.

## When the model fails

`AiExecutionService` handles all failures in one place, so callers always receive a result.

| Problem | Reaction |
|---|---|
| No answer within `AI_TIMEOUT` (90 s) | Fallback at once; a second wait would not help the user |
| Connection error | One more attempt after a short pause, then fallback |
| Invalid output | One more attempt, then fallback. This does not count as an outage. |
| Three failures in a row | Circuit breaker opens for 60 s and the fallback answers immediately |
| Server stopped during an analysis | The maintenance job restarts it |

## Two kinds of vectors

| | Semantic | Lexical |
|---|---|---|
| Source | `nomic-embed-text` through Ollama | Feature hashing in Java |
| Finds | The same meaning in different words | The same or similar words |
| Available | When the model is | Always |
| Default threshold for duplicates | 0.78 | 0.35 |
| Default threshold for knowledge | 0.60 | 0.22 |

Vectors from different models cannot be compared, so each kind has its own column and its own thresholds. Semantic search is used once at least 90% of the rows have a vector from the current model. Before that, for instance after a model change, lexical search takes over while missing vectors are added in the background.

Administrators can change the thresholds under **Settings → AI and thresholds**. The defaults are starting values and should be checked against real tickets.

## RAG: answers from documentation

```mermaid
flowchart LR
    subgraph Indexing
        U["PDF, TXT, Markdown"] --> X["Extract text"] --> C["Split into chunks<br/>900 characters, 150 overlap"] --> V["Two vectors per chunk"] --> P[("pgvector")]
    end
    subgraph Question
        Q["Question"] --> QV["Vector"] --> S["Top 5 above the threshold,<br/>filtered by audience and topic"]
        P --> S
        S --> N{"Anything found?"}
        N -- no --> K["'I could not find this'<br/>the model is not asked"]
        N -- yes --> M["Model answers from<br/>numbered excerpts"]
        M --> Z["Check the citations"] --> O["Answer with sources"]
    end
```

- **Chunks** follow the headings of a document, and each keeps its heading for context and citation.
- **Audience** is part of the SQL query. A support-only passage never reaches a prompt for an employee, so no clever question can extract it.
- **Citations** must refer to excerpts that were actually supplied. An answer without a valid source is not accepted.
- **Unknown questions** get a fixed, honest reply and a link to create a ticket.

## Duplicate detection

The title and description become a vector that is compared with unfinished tickets by cosine similarity. It runs while someone types a new ticket, on each ticket page and across open tickets.

Tickets are never merged. A member of support can link a ticket to the main one and remove the link again. Analytics groups similar tickets in the same way to show recurring incidents.

## Safety and privacy

| Risk | Measure |
|---|---|
| Personal data in prompts | Only title, description or question are sent, never names or accounts from the database. Email addresses, phone numbers, card numbers and typical secrets are masked. |
| Instructions hidden in a ticket | Content is delimited and declared as data, and imitation delimiters are removed. More importantly, the model has no tools and no write access. |
| Invented values | Output must fit the expected JSON structure and the allowed enum values. |
| Dangerous commands | `CommandSafetyFilter` removes steps such as `rm -rf`, `DROP TABLE` or disabling a firewall. The application never runs commands. |
| Overconfidence | Confidence, engine and sources are visible, and a person decides. |

Masking by pattern has limits: a name written in the description stays there. With a local model this data does not leave your network. Before connecting a cloud provider, that needs a fresh look.

## Measuring quality

Every decision is stored in `ai_feedback`. Analytics shows how many suggestions were accepted, edited or rejected, the share of fallbacks and the average duration. The acceptance rate counts only suggestions accepted without changes.
