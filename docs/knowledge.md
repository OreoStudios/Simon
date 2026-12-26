# Knowledge

`scripts/index.sh <SmartMenus checkout>` writes `data/knowledge.jsonl.gz` and `data/code.jsonl.gz`. The Docker image does this itself, for the SmartMenus
commit in the `Dockerfile`. Change that commit for every SmartMenus release.

The knowledge bundle holds:

- **The guide**, `knowledge/guide.md`. Written from the 4.0 source code because parts of the README and some example menus describe things 4.0 does not do.
  It wins over other passages. **Read it again for every release.**
- **Published files**: README, dialog and release notes, example menus, `config.yml`, `lang.yml`, `plugin.yml`. README sections that 4.0 contradicts are
  listed in `scripts/index.sh`. Example menus that fail the menu check are skipped with a warning.
- **Facts from Java**: configuration keys with defaults, accepted values and messages.

A passage that looks like it contains a credential is skipped with a warning.

## Source code

The code is the source of truth. For every support question a separate model call first reads the best matching methods from `code.jsonl.gz` and returns facts.
They win over the guide, and the guide wins over the rest of the documentation. `code.jsonl.gz` holds every Java file of the plugin. Without that file Simon answers from the documentation only. With OpenAI it is off unless `SIMON_OPENAI_READS_SOURCE=true`.

## Search

Each question becomes English keywords for a word search (BM25). If `bge-m3` was installed while indexing, a search by meaning runs too and both rankings
are merged. Without it, as in the Docker image, the word search works alone. The index is in memory.
