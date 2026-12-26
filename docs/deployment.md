# Deployment

```sh
cp .env.example .env                              # fill in SIMON_API_KEYS
# copy knowledge.jsonl.gz and code.jsonl.gz to data/ on the server
docker compose up -d --build
docker compose exec ollama ollama pull qwen3:8b
docker compose exec ollama ollama pull bge-m3     # only if the bundle was indexed with it
```

Simon listens on 127.0.0.1:8081, so it can run next to ZYRA on 8080. Put HTTPS in front of it. If a bundle file is missing, Docker creates a folder in
its place: Simon then stops with "No knowledge bundle". Remove the `code.jsonl.gz` line from `compose.yaml` if you do not ship that file.

The compose file asks for no GPU. A question takes one short and one long model call, a menu two to four long ones. Measure that with your model
before opening it to users: on a CPU it can take minutes, and Discord drops an answer that takes longer than 15 minutes.

## OpenAI

Set `SIMON_PROVIDER=openai` and `OPENAI_API_KEY` in `.env`. Set a monthly budget in the OpenAI project first: Simon limits requests per user, not the total
cost. Questions, conversations, pasted menus and the problem lines of logs are then sent to OpenAI. Tell your users.

## Discord

Create a new application in the Discord developer portal, separate from ZYRA's. See [discord-bot](../discord-bot/README.md).

## Updates

After a SmartMenus release: check `knowledge/guide.md` and the [menu check](menus.md), run `scripts/index.sh`, replace the bundles, restart. Back up the `menus` volume.
