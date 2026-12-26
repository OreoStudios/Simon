# SmartMenus 4.0 guide

## Files and commands
Menus are YAML files in `plugins/SmartMenus/guis/`, also in subfolders. The first key in a file is the menu id. One file can hold several menus.
After a change run `/smartmenus reload`. Aliases: `/sm`, `/smenu`, `/smenus`, `/smartmenu`, `/gui`, `/ogui`, `/omenu`.

| Command | What it does | Permission |
| --- | --- | --- |
| `/smartmenus open <id> [player]` | Opens a menu | `smartmenus.open` |
| `/smartmenus reload` | Reloads menus, patterns, messages and item levels | `smartmenus.reload` |
| `/smartmenus editor` | In-game editor | `smartmenus.editor` |
| `/smartmenus captureitem <menu id> <slot> [item name]` | Puts the held item into a menu | `smartmenus.captureitem` |
| `/smartmenus convert <cp, dm or zm> <file>` | Converts a menu of another plugin | `smartmenus.convert` |
| `/smartmenus itemlevel give, set, check or list` | Item levels | `smartmenus.itemlevel` |

There is no `/smartmenus list`. A command from a menu's `commands:` needs `smartmenus.command.<menu id>`, which everybody has by default.
Opening it for another player's data (`/command <player>`) needs `smartmenus.command.<menu id>.others` or `smartmenus.command.others`.
If another plugin already owns a command name, SmartMenus skips it and logs that. Choose another name in `commands:`.
The example menus come back after every restart while `regenerate-default-guis: true` is set in config.yml.

## A complete menu
```yaml
my_shop:
  title: "&6&lItem Shop"
  rows: 3
  commands: [shop]
  items:
    border:
      slots: [0-9, 17-26]
      material: BLACK_STAINED_GLASS_PANE
      name: "&8"
    diamond:
      slot: 13
      material: DIAMOND
      name: "&bDiamond"
      lore:
        - "&7Price: &a$100"
      conditions:
        - type: VAULT_MONEY
          amount: 100
      actions:
        - type: CONSOLE_COMMAND
          command: "give {player} diamond 1"
        - type: PLAYER_MESSAGE
          message: "&aYou bought a diamond!"
    close:
      slot: 22
      material: BARRIER
      name: "&cClose"
      close: true
```
Slots count from 0 at the top left, 9 per row. `rows` is 1 to 6. `fill:` with a material and name fills every empty slot.

## Actions
Actions are always a list of entries with `type:`. Text such as `"[console] give {player} diamond"` or `"[message] Hello"` is ignored without
an error: the button then does nothing.

| type | Other keys |
| --- | --- |
| PLAYER_MESSAGE, BROADCAST, ACTION_BAR | `message` |
| TITLE | `title`, `subtitle`, `fade-in`, `stay`, `fade-out` in ticks |
| SOUND, BROADCAST_SOUND | `sound` such as UI_BUTTON_CLICK, `volume`, `pitch` |
| CONSOLE_COMMAND, PLAYER_COMMAND | `command` |
| RANDOM_CONSOLE_COMMAND, RANDOM_PLAYER_COMMAND | `commands`, one of them is run |
| CHANCE_REWARD | `rewards`: list of `chance` in percent, `commands` list, `messages` list. At most one reward is given |
| OPEN_GUI | `gui`: menu id |
| BACK | Goes to the menu before this one |
| CLOSE_INVENTORY | |
| TELEPORT | `world`, `x`, `y`, `z`, `yaw`, `pitch` |
| SERVER_CONNECT | `server` |
| OPEN_BEDROCK_FORM, OPEN_BEDROCK_DIALOGUE | `gui` |
| SCRIPT | `script` |

`close: true` on a button closes the menu after the actions. The old `commands:` list on a button runs console commands, but it is ignored when
the button also has `actions`. A menu can have `open-actions` and `close-actions`.

## Left and right click
`actions` run for every click. `click_actions` holds other actions per click type: LEFT, RIGHT, SHIFT_LEFT, SHIFT_RIGHT, MIDDLE, DROP, NUMBER_KEY,
DOUBLE_CLICK, SWAP_OFFHAND.
```yaml
click_actions:
  LEFT:
    - type: PLAYER_MESSAGE
      message: "&aLeft"
  RIGHT:
    - type: PLAYER_MESSAGE
      message: "&eRight"
```
Conditions are checked and paid for every click type alike. To buy with one price and sell with another, use two buttons.

## Conditions and prices
`conditions` on a button are checked on every click. If all pass, the costs are taken and the actions run. Costs are VAULT_MONEY, XP_LEVEL,
XP_POINTS, ITEM, ITEM_CUSTOM_MODEL, ITEMSADDER, NEXO and OESSENTIALS_CURRENCY. If one fails, the player gets a message from lang.yml and nothing is taken.
To sell an item, use an ITEM condition and give money with a CONSOLE_COMMAND such as `eco give {player} 50`.

| type | Other keys |
| --- | --- |
| VAULT_MONEY | `amount`. Needs Vault and an economy plugin |
| XP_LEVEL, XP_POINTS | `amount` |
| ITEM | `material`, `amount` |
| ITEM_CUSTOM_MODEL | `material`, `custom_model_data`, `amount` |
| ITEMSADDER, NEXO | `item_id`, `amount` |
| OESSENTIALS_CURRENCY | `currency`, `amount` |
| OESSENTIALS_WARPS | `warp`, `check_exists`, `check_permission` |
| AT_WARP | `warp`, `radius` |
| PERMISSION | `permission`, not `value`. There is no `deny-message` |
| LUCKPERMS_GROUP | `group`, `include_inherited`, `negate`, `error_message` |
| WORLD | `world` or `worlds`, `blacklist` |
| WORLDGUARD_REGION | `region`, `require_member` |
| WEATHER | `weather`: clear, rain or thunder |
| PLACEHOLDER | `placeholder`, `operator` (==, !=, >, <, >=, <=, contains), `value`, `error_message`. Needs PlaceholderAPI |
| PLACEHOLDER_EQUALS, PLACEHOLDER_CONTAINS | `placeholder`, `value`, `ignore_case` |
| PLACEHOLDER_GREATER_THAN, PLACEHOLDER_LESS_THAN | `placeholder`, `value` |
| EXPRESSION | `expression`, for example "%player_level% >= 10" |
| MODELED_NPC | `npc_id`, `radius` |

A condition with an unknown type is dropped with a warning in the log. The button then works without it, so a shop button becomes free.

## Hide a button or show another one
`view-requirements` takes the same conditions but only decides whether the button is shown. Nothing is paid. `else-item` is shown instead.
An else-item can have `actions`, but its `commands` and `conditions` are ignored. Write `else-item`, not `else_item`.
```yaml
vip:
  slot: 4
  material: NETHER_STAR
  name: "&eVIP"
  view-requirements:
    - type: PERMISSION
      permission: group.vip
  else-item:
    material: GRAY_DYE
    name: "&7VIP only"
  actions:
    - type: PLAYER_MESSAGE
      message: "&aWelcome!"
```
This is also how a button shows an on and an off state. `open-requirements` on the menu decides who can open it.

## Navigation between menus, pages, back button
Use the actions `OPEN_GUI` and `BACK`:
```yaml
actions:
  - type: OPEN_GUI
    gui: second_menu
```
The button types INVENTORY, BACK, HOME, MAIN_MENU, NEXT, PREVIOUS, JUMP, PAGINATION and SWITCH, and the keys `inventory`, `to-page`, `elements`, `main_menu`
and `buttons`, stand in some example menus but do nothing in version 4.0. For several pages make one menu per page and connect them with OPEN_GUI.

## List online players, worlds or an inventory
`type: DYNAMIC_PAGINATION` with a `source` fills its slots, one entry per slot. Sources: ONLINE_PLAYERS, WORLDS, PLAYER_INVENTORY, PLAYER_ENDERCHEST,
PERMISSION_GROUPS. There are no further pages: entries that do not fit are not shown, so give it enough slots.
```yaml
players:
  type: DYNAMIC_PAGINATION
  source: ONLINE_PLAYERS
  slots: [9-44]
  material: PLAYER_HEAD
  name: "&a%player_name%"
  actions:
    - type: PLAYER_COMMAND
      command: "msg %player_name% hi"
```
Placeholders: `%player_name%`, `%player_world%`, `%player_health%`, `%player_level%`, `%player_ping%`, `%world_name%`, `%world_players%`,
`%item_material%`, `%item_name%`, `%item_amount%`, `%group_name%`, `%group_weight%`.

## Ask for text in chat
```yaml
nickname:
  type: CHAT_INPUT
  slot: 13
  material: NAME_TAG
  name: "&eChange nickname"
  chat-input-type: TEXT
  chat-prompt: "&eType your new nickname, or cancel"
  actions:
    - type: PLAYER_COMMAND
      command: "nick %input%"
```
`chat-input-type` is TEXT, NUMBER or ONLINE_PLAYER. `chat-cancel-word` is `cancel` by default. `conditions` are not checked for this button: put it in a menu of its
own that is opened by a button with the conditions. Never use typed text in a CONSOLE_COMMAND, also not a NUMBER, which can be negative.

## Item slots that players fill
`type: INPUT` lets players put an item into the slot. `on-place` holds the actions, `remove-on-place: true` (default) takes the item. Placeholders:
`%input_item_material%`, `%input_item_name%`, `%input_item_amount%`. A `cooldown` works here.

## Cooldowns and daily rewards
A cooldown belongs to a whole menu (`cooldown:`) or to an INPUT slot. On a normal button it does nothing.
```yaml
cooldown:
  duration: "1d"
  bypass-permission: "rewards.bypass"
  message: "&cWait %time_left%."
```
`duration` is written like 30s, 12h or 1d12h, or use `days`, `hours`, `minutes`, `seconds`. Other keys: `title`, `subtitle`, `action-bar`, `sound`, `id`.
Opening the menu starts the cooldown. The BACK action opens a chest menu again without checking its cooldown or requirements, but a DIALOG is always checked.
So the safe way to give a daily reward is a dialog with a cooldown and a claim button:
```yaml
daily_reward:
  type: DIALOG
  title: "&6Daily reward"
  commands: [daily]
  cooldown:
    duration: "1d"
  dialog:
    body:
      - type: TEXT
        text: "&7Claim it now: opening this window counts."
    buttons:
      - label: "&aClaim"
        actions:
          - type: CONSOLE_COMMAND
            command: "give {player} diamond 1"
```
Cooldowns are saved in cooldowns.yml, in Redis for several servers, or in the player's data (PDC): `cooldown-storage.type` in config.yml.

## Forms (dialogs)
`type: DIALOG` with a `dialog:` block opens a native Minecraft window. It needs Paper 1.21.8 and a client that knows dialogs. It has no `items` and no animations.
- `dialog.type`: MULTI_ACTION, or CONFIRMATION with exactly two buttons. `columns` 1 to 10. `close-on-escape`.
- `body`: entries of type TEXT (`text`) or ITEM (`material`, `text`).
- `inputs`: TEXT and MULTILINE_TEXT (`max-length` up to 4096), BOOLEAN (`default`), SINGLE_OPTION (`options`, `default-index`), NUMBER_RANGE (`min`, `max`, `step`, `default`).
- `buttons`: `label`, `conditions`, `actions`. Actions use an answer as `%key%`. BOOLEAN gives true or false, NUMBER_RANGE gives a decimal such as 30.0.
One mistake in the dialog block stops the whole menu from loading, with the reason in the log. Do not put typed text into a CONSOLE_COMMAND.

## Colours
Chest menus understand `&a` codes, `&#ff8800`, `<gradient:#ff0000:#ffff00>text</gradient>` and `<rainbow>text</rainbow>`. MiniMessage tags such as `<green>` only
work in dialogs and in the messages of CHANCE_REWARD, elsewhere players see the tag. Text without a colour is shown in italics.

## Placeholders
`{player}` and `%player%` are the player who has the menu open. `%target_name%` is the player whose data is shown. `%arg_<key>%` is the answer a player gave in the last dialog.
All PlaceholderAPI placeholders work in titles, names, lore, messages and commands when PlaceholderAPI is installed.

## Command arguments, open a menu for another player
A command from `commands:` accepts one optional argument: the name of an online player, whose data the menu then shows (`%target_name%`, and sources such as
PLAYER_ENDERCHEST). The `args:` block of a menu is read but has no effect in 4.0: other arguments are refused with the usage message.
To ask for a value, use a dialog input or a CHAT_INPUT button.

## Items from other plugins and special items
`material: hdb:1234` uses a HeadDatabase head. For an ItemsAdder or Nexo item set
`item_type: itemsadder` or `item_type: nexo` and write its id in `material`, for example `material: "iasurvival:ruby"`. In 4.0 `item_id` alone is not used to
show the item. (ITEMSADDER and NEXO conditions do read `item_id`.) `custom_model_data`, `glow: true`, `amount`,
`item_flags: [HIDE_ATTRIBUTES]`, `enchantments: {sharpness: 5}`. `update: true` refreshes the menu after a click.

## Animations
```yaml
animations:
  border:
    interval: 8
    playback: LOOP
    frames:
      - slots:
          "0-8": { material: RED_STAINED_GLASS_PANE, name: "&8" }
      - slots:
          "0-8": { material: BLUE_STAINED_GLASS_PANE, name: "&8" }
```
`interval` is in ticks, 20 are one second. `playback`: LOOP, ONCE, REVERSE, PING_PONG. Also `start-delay`, `loops` (0 is endless), `autoplay`, and `duration` per frame.
Two animations must not share slots.

## Full screen with the player's inventory
`use_bottom_inventory: true` and `bottom_items` with slots 0 to 35 use the lower half too. `bottom_inventory_mode: DEFAULT` puts the real items away and
back again. `PACKET_EVENT` only shows items to the client and needs the PacketEvents plugin.

## Bedrock players
`auto-convert: true` shows a chest menu as a form to Bedrock players. It needs Floodgate and Geyser. A `bedrock:` block defines an own form and wins over auto-convert.

## Reusable patterns
A file in `plugins/SmartMenus/patterns/` holds `patterns:`, below it `<pattern id>:`, and below that `items:`. A menu uses it with `patterns: [<pattern id>]` and must have an `items:` section itself.

## Convert menus of other plugins
Put the files into `plugins/SmartMenus/converter/commandpanel/`, `deluxemenus/` or `zmenus/` and run `/smartmenus convert cp <file>`, `dm <file>` or `zm <file>`.
The result is in `plugins/SmartMenus/guis/converted/`. Check it and run `/smartmenus reload`.

## Open a menu by clicking an NPC
`npc_id: 5` on a menu opens it when a player clicks that ModeledNPCs npc.

## A button does nothing, common causes
1. Actions are written as text such as "[console] ..." and not as entries with `type:`.
2. The button uses type INVENTORY, BACK, HOME, NEXT, PREVIOUS, JUMP or SWITCH, which do nothing in 4.0. Use the actions OPEN_GUI and BACK.
3. It has both `commands` and `actions`: `commands` are ignored.
4. The action type is misspelt. Nothing is logged for that.
5. The command itself fails. Try it in the console.
6. The slot is used by another button further down in the file, which replaces it.

## A menu does not open, common causes
1. The log says "No GUI definitions found": the menu id is missing above title and items, or the YAML indentation is wrong.
2. The file is not in `plugins/SmartMenus/guis/` or `/smartmenus reload` was not run.
3. Another plugin owns the command. Try `/smartmenus open <id>`.
4. An `open-requirements` condition or the menu's cooldown stops the player.
5. A dialog has a mistake: the log says "Failed to load GUI" with the reason.
