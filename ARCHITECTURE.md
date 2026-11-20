# Architecture

Everything runs inside the Forge mod in `mc-mod/`, on the client.

## Packages (`mc-mod/src/main/java/com/mctutor/`)

| Package | Responsibility |
|---|---|
| `client/command` | `/aitutor`, `/mctutor export\|query`, `/mctutordebug` |
| `client/context` | Game context collection: inventory, position, mods, `ModpackFingerprint`, `AdvancementCollector`, `ActivityRecorder` |
| `client/knowledge` | Knowledge pack export (recipes, tags, advancement tree), `KnowledgeIndex`, `RecipeChain` |
| `client/engine` | `DeepSeekClient`, `EngineConfig`, `ToolLoop`, `AnswerService`, `TutorEngine` (entry for `/aitutor`), lookup tools |
| `knowledge` | `Bm25Index`, `ModKnowledgeBase` (one document per item, block, creature, mod), `ModCapabilities` (registry profile of a mod) |
| `knowledge/guide` | Mod guides: `GuideParser`, `GuideLibrary` (folders, BM25 search), `ModGuides` (bundled and config folders, installed-mod filter) |
| `gametest` | In-world GameTests |

## Mod guides

Guides are markdown notes in `mc-mod/src/main/resources/mod_guides/<modid>/`,
bundled in the jar, plus `config/mctutor/mod_guides/<modid>/` for the user's
own (a file there replaces a bundled file of the same name). A folder is
loaded only if it has a `sources.md`. Each file may start with front matter
(`title`, `sources`, `aliases`); the body is cut into passages at `## `
headings and at paragraph breaks past 900 characters. The BM25 tokenizer
splits Han text into bigrams, so Chinese questions match.

`mod_guides/skipped.txt` lists loaded mods left without a guide (libraries).
The `everyLoadedModHasAGuideOrIsSkipped` GameTest fails for any other loaded
mod without a guide.
