# API

Every request needs `X-Simon-Key`, the key of the calling application, and `X-Simon-User`, the id of the user that
application has authenticated. Never put the key in a web page: the website's own backend calls Simon.

| Request | Purpose |
| --- | --- |
| `POST /api/v1/agent/ask` | `{"message": "...", "conversationId": null}`. Questions, pasted menus and logs, menu requests |
| `GET /api/v1/menus/{id}` | Downloads menus built for this user |
| `POST /api/v1/menus/validate` | Multipart field `file`, a menu `.yml` or a ZIP. Returns `valid` and `problems` |
| `POST /api/v1/discord/ask` | Used by the Discord bot, answers 202 and edits the Discord reply later |
| `POST /api/v1/discord/message` | A message of the support channel. Answers 202, then replies in Discord if the message needs support |
| `GET /api/v1/status` | Public |

Send `conversationId` back to continue. `menus` is null when none were built.

```json
{"message": "...", "conversationId": "uuid", "sources": ["SmartMenus 4.0 guide > Actions"], "menus": {"id": "uuid", "name": "food_shop"}}
```

401 unknown key, 400 missing user or message, 429 hourly limit, 503 busy (see `Retry-After`), 502 the model failed.

Conversations live in memory: 12 turns each, 1000 conversations, gone after a restart. Menus are kept on disk.

## Settings

| Variable | Default | |
| --- | --- | --- |
| `SIMON_API_KEYS` | required | `website=<key>,discord=<key>`, at least 24 characters each |
| `SIMON_PROVIDER` | `ollama` | `ollama` or `openai` |
| `SIMON_CHAT_MODEL` | `qwen3:8b` | Any Ollama model that supports tools |
| `OPENAI_API_KEY` | | Required for `openai` |
| `SIMON_OPENAI_MODEL` | `gpt-6.1-terra` | |
| `SIMON_OPENAI_EFFORT` | `low` | `none`, `low`, `medium`, `high`: reasoning before each answer |
| `SIMON_OPENAI_READS_SOURCE` | false | Send the source code that matches each question to OpenAI. Without it, OpenAI answers from the documentation only |
| `SIMON_REQUESTS_PER_HOUR` | 40 | Per user |
| `SIMON_PARALLEL` | 1 | Questions at the same time, raise it with `OLLAMA_NUM_PARALLEL` |
| `SIMON_CONTEXT` | 12288 | Ollama only: model context in tokens |
| `SIMON_MODEL_TIMEOUT` | 5m | Per model call |
| `SIMON_THINKING` | false | Ollama only: slower, for reasoning models |
| `SIMON_KNOWLEDGE_BUNDLE`, `SIMON_CODE_BUNDLE`, `SIMON_MENUS` | `data/...` | Files and folder |
| `OLLAMA_BASE_URL` | `http://localhost:11434` | |
