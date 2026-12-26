# Architecture

```
website backend ─┐                       ┌─ knowledge   search in the bundle
Discord bot ─────┼─ security ─ agent ────┼─ diagnostics log problems, addresses masked
test page ───────┘   key, user, limit    ├─ generation  specification → YAML → check → ZIP
                                         └─ Ollama or OpenAI
```

| Module | Job |
| --- | --- |
| `agent` | Plans a question, answers it or designs menus, remembers conversations, serves the API |
| `knowledge` | The bundle and its search |
| `ingestion` | Builds the bundle (`index` profile) |
| `generation` | Menu specification, builder, linter and storage |
| `diagnostics` | Finds the lines that matter in a server log |
| `security` | API keys, users, hourly limits |

`ApplicationModules.verify()` checks the module boundaries in the tests.
Simon started from the code of ZYRA, the agent for CustomiZer. The two are independent and share nothing at runtime.
