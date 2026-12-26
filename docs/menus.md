# Menus

The model fills in a specification (`MenuSpec`). `MenuBuilder` turns it into YAML, `MenuLinter` checks the result, and the model gets up to three
attempts to correct what they find. The user receives a ZIP to unzip into `plugins/SmartMenus/`, then runs `/smartmenus reload`.

Before building, Simon asks for what it cannot guess, such as warp names. After three rounds of questions it decides the rest itself.

The specification only offers what SmartMenus 4.0 really does: buttons, player lists, chat questions and forms, with prices, requirements and actions.
It leaves out what would look right and not work, for example cooldowns on single buttons. Daily rewards become a form with a cooldown.

Two rules protect the server:

- Text or numbers that players type in chat, and text fields of forms, are refused in console commands.
- A price is charged for every click type, so a button with a price cannot have a separate right click.

## The check

`MenuLinter` also checks menus that people paste, attach or upload. It knows the keys, actions and conditions 4.0 reads, materials, slots, dialogs and
animations. It does not know actions and conditions that other plugins register, and says so.

It was written from the 4.0 source code and does not load the plugin. **Update it, `MenuBuilder` and `knowledge/guide.md` when SmartMenus changes.**
No generated menu has been opened on a Minecraft server by the tests.
