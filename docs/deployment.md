# Deployment

```sh
cp .env.example .env              # fill in SIMON_API_KEYS
docker compose up -d --build
```

The build fetches SmartMenus and indexes it. The first start downloads the AI model, about 5 GB for `qwen3:8b`; until then Simon answers with an error.
Simon listens on 127.0.0.1:8081, so it can run next to ZYRA on 8080. Put HTTPS in front of it.

## Coolify

1. Add a resource from the public repository `https://github.com/OreoStudios/Simon`, branch `main`, build strategy Docker Compose, compose file `/compose.yaml`.
2. Give the service `simon` a domain with the container port, for example `https://simon.example.com:8080`. The port only tells Coolify where to send
   requests, visitors use the address without it. The other services need no domain.
3. Fill in the environment variables:

| Variable | Value |
| --- | --- |
| `SIMON_API_KEYS` | `website=<key 1>,discord=<key 2>`, each from `openssl rand -hex 24` |
| `SIMON_DISCORD_KEY` | `<key 2>` again |
| `SIMON_URL` | `https://simon.example.com`, without the port |
| `DISCORD_BOT_TOKEN` | The bot token. Enter it here only |
| `DISCORD_GUILD_ID` | Your server's id, optional. `/simon` then appears at once, in that server only |
| `DISCORD_CHANNEL_ID` | Optional support channel, needs Message Content Intent |

4. Deploy. Another program on port 8081 of the server is solved with `SIMON_PORT`.

## Speed

The compose file asks for no GPU. A question takes one short and one long model call, a menu two to four long ones. Measure that with your model
before opening it to users: on a CPU it can take minutes, and Discord drops an answer that takes longer than 15 minutes.

## OpenAI

Set `SIMON_PROVIDER=openai` and `OPENAI_API_KEY` in `.env`. Set a monthly budget in the OpenAI project first: Simon limits requests per user, not the total
cost. Questions, conversations, pasted menus and the problem lines of logs are then sent to OpenAI. Tell your users.

## Discord

Create a new application in the Discord developer portal, separate from ZYRA's. See [discord-bot](../discord-bot/README.md).

## Updates

After a SmartMenus release: check `knowledge/guide.md` and the [menu check](menus.md), change the commit in the `Dockerfile`, deploy again. Back up the `menus` volume.
