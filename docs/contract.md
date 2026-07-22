# Communication Contract: Mod ↔ Python (`/ask`)

This document is the single source of truth for the HTTP contract between the
Minecraft Mod (client) and the Python AI Engine (server). Both ends MUST conform
to the schemas defined here.

## Endpoint

| Property     | Value                              |
| ------------ | ---------------------------------- |
| Method       | `POST`                             |
| URL          | `http://127.0.0.1:8000/ask`        |
| Content-Type | `application/json; charset=utf-8`  |
| Accept       | `application/json`                 |

The server binds to loopback (`127.0.0.1`) only. This is a local, single-player
assistant service; no external exposure is expected in this milestone.

## Request (Mod → Python)

The Mod collects the current game context on the client side and sends it
together with the player's question.

### Request fields

| Field        | Type     | Required | Description                                             |
| ------------ | -------- | -------- | ------------------------------------------------------- |
| `question`   | string   | yes      | The player's natural-language question.                 |
| `context`    | object   | yes      | Snapshot of the current game context (see below).       |
| `session_id` | string   | no       | Reserved for multi-turn sessions. May be empty/omitted. |

### `context` object

| Field       | Type              | Required | Description                                              |
| ----------- | ----------------- | -------- | -------------------------------------------------------- |
| `position`  | object            | yes      | Player block position `{ x, y, z }` (integers).          |
| `dimension` | string            | yes      | Dimension resource id, e.g. `minecraft:overworld`.       |
| `biome`     | string            | yes      | Biome resource id, e.g. `minecraft:plains`.              |
| `inventory` | array of objects  | yes      | Player inventory items (may be empty).                   |
| `mods`      | array of objects  | yes      | Installed mods (may be empty).                           |

#### `position` object

| Field | Type    | Required | Description   |
| ----- | ------- | -------- | ------------- |
| `x`   | integer | yes      | Block X coord |
| `y`   | integer | yes      | Block Y coord |
| `z`   | integer | yes      | Block Z coord |

#### `inventory[]` item object

| Field   | Type    | Required | Description                                    |
| ------- | ------- | -------- | ---------------------------------------------- |
| `item`  | string  | yes      | Item resource id, e.g. `minecraft:oak_log`.    |
| `count` | integer | yes      | Stack count (>= 1).                            |

#### `mods[]` item object

| Field     | Type   | Required | Description                       |
| --------- | ------ | -------- | --------------------------------- |
| `id`      | string | yes      | Mod id, e.g. `mctutor`.           |
| `version` | string | yes      | Mod version string, e.g. `1.0.0`. |

### Request example

```json
{
  "question": "我下一步做什么",
  "context": {
    "position": { "x": 128, "y": 64, "z": -256 },
    "dimension": "minecraft:overworld",
    "biome": "minecraft:plains",
    "inventory": [
      { "item": "minecraft:oak_log", "count": 12 },
      { "item": "minecraft:cobblestone", "count": 34 }
    ],
    "mods": [
      { "id": "minecraft", "version": "1.20.1" },
      { "id": "forge", "version": "47.2.0" },
      { "id": "mctutor", "version": "1.0.0" }
    ]
  },
  "session_id": ""
}
```

## Response (Python → Mod)

The server returns a structured answer. In milestone 1 the Python side is a stub
that echoes the question and summarizes the received context; later milestones
fill in real Facts/Knowledge/Planner/LLM logic while keeping this shape stable.

### Response fields

| Field        | Type            | Required | Description                                                        |
| ------------ | --------------- | -------- | ------------------------------------------------------------------ |
| `answer`     | string          | yes      | The assistant's answer, shown in the in-game chat.                 |
| `sources`    | array of string | yes      | Explainability: references/evidence used. May be empty.            |
| `confidence` | number          | yes      | Confidence score in the range `[0.0, 1.0]`.                        |
| `next_steps` | array of string | yes      | Suggested next actions for the player. May be empty.               |

### Response example

```json
{
  "answer": "你在平原生物群系，手上有橡木和圆石。建议先造工作台和木镐。",
  "sources": ["stub:echo"],
  "confidence": 0.5,
  "next_steps": [
    "用橡木合成木板和工作台",
    "制作木镐去挖石头"
  ]
}
```

## Error handling

On invalid input (schema mismatch, missing required fields), the server responds
with a non-`200` status (e.g. `422 Unprocessable Entity`) and a JSON body
describing the error. The Mod SHOULD surface a friendly message in chat and
avoid blocking the game tick.

### Error response example

```json
{
  "detail": [
    {
      "loc": ["body", "question"],
      "msg": "field required",
      "type": "value_error.missing"
    }
  ]
}
```

## Versioning

This contract is versioned implicitly with the milestone. Any breaking change to
field names, types, or semantics MUST update this document first, since it is the
authoritative reference for both ends.
