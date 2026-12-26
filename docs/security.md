# Security

- **Knowledge bundle**: what it holds can be quoted to users, so treat everything in it as public.
- **Source code** in `code.jsonl.gz` is only read by a separate model call that never sees the user's message. It returns short facts, and a filter
  drops those with code, internal names or copied lines.
- **Keys** are required from every address, also localhost. Simon trusts an application to name its user correctly. Give each application its own key.
- **Users** only reach their own menus. In Discord, anybody can continue a conversation by replying to Simon's message.
- **Logs** are reduced to warnings and errors, and IP addresses and credentials are masked. **Pasted menus are sent to the model as they are.**
- **Uploads** are read in memory with limits on size and file count, and safe YAML parsing. Nothing is executed.
- **Discord**: mentions are disabled. Attachments are only read from Discord's file host. The bot sends its token with each support channel message,
  which is used for that reply only, never stored or logged.
- **The model** can search the bundle and nothing else.
- **Generated menus** can run console commands if the user asked for that. Read a menu before installing it.
