# Simon

AI support agent for the [SmartMenus](https://github.com/OreoStudios/SmartMenus-V2) plugin, by Oreo Studios.

- **Answers questions** about SmartMenus 4.0 in the user's language, from a hand-checked guide, the documentation and the plugin's source code.
- **Checks menus**: paste or attach a `.yml` and Simon names the mistakes SmartMenus ignores silently, such as `"[console] ..."` actions.
- **Builds menus**: shops, hubs, reward and staff menus, forms. The model only decides what goes in; code writes and checks the YAML.
- **Reads server logs**, with addresses and credentials masked.

People reach it through an HTTP API for a website, a Discord bot (`/simon`, native OWLang on OWCord), or the test page at `/`.
It runs on Ollama for free, or on OpenAI. Java 21, Spring Boot, Spring Modulith, Spring AI.

## Start

```sh
mvn package                                        # needs Java 21
scripts/index.sh ../SmartMenus-V2                  # builds the knowledge from a SmartMenus checkout
cp .env.example .env                               # fill in SIMON_API_KEYS
docker compose up -d --build
docker compose exec ollama ollama pull qwen3:8b
```

Then open http://localhost:8081. For the bot see [discord-bot](discord-bot/README.md).

## Documentation

[Architecture](docs/architecture.md) · [API and settings](docs/api.md) · [Knowledge](docs/knowledge.md) · [Menus](docs/menus.md) ·
[Deployment](docs/deployment.md) · [Security](docs/security.md)
