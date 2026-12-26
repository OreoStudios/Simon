# Simon Discord bot

`/simon question [file]`, native OWLang (LLVM) on OWCord. The bot shows "thinking", passes the question to Simon, and Simon
writes the answer into that reply, with the menus attached if it built some. Each user has one conversation per channel.

| Variable in the container | In `.env` | |
| --- | --- | --- |
| `DISCORD_BOT_TOKEN` | same | From the Discord developer portal. Use an application of its own, not ZYRA's |
| `SIMON_URL` | same | Simon's `https://` address, OWLang's HTTP client accepts nothing else |
| `SIMON_KEY` | `SIMON_DISCORD_KEY` | The `discord` key of `SIMON_API_KEYS` |
| `DISCORD_GUILD_ID` | same | Optional. Registers the command in one server only, for testing |
| `DISCORD_CHANNEL_ID` | same | Optional. Also answers normal messages in this one channel |

```sh
docker compose up -d --build      # compiles the bot, runs its offline tests, starts it next to Simon
```

Without `DISCORD_BOT_TOKEN` the container stays idle. Invite the bot with the scopes `bot` and `applications.commands`. Without a support channel it needs no intents and cannot read messages.

## Support channel

With `DISCORD_CHANNEL_ID` set, people just write in that channel. Simon replies to questions, problems and menu requests, and
stays silent for small talk, for bots, and when someone replies to another person. Every message in the channel is sent to
Simon and its model, also the ones it does not answer, so tell your users. Each one counts towards the hourly limit.
People can attach a log or a menu `.yml`, and anybody can go on with a conversation by replying to one of Simon's messages.

- Turn on **Message Content Intent** under Bot in the developer portal, otherwise Discord closes the connection.
- The bot needs View Channel, Send Messages, Attach Files and Read Message History there.
