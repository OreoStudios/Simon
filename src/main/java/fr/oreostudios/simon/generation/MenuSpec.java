package fr.oreostudios.simon.generation;

import java.text.Normalizer;
import java.util.*;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * What the model fills in. It never writes YAML: {@link MenuBuilder} turns this into files, so indentation and invented
 * keys cannot happen. It only offers what SmartMenus really does, which is less than its bundled examples suggest.
 */
public record MenuSpec(
        @ToolParam(description = "Name of the whole set: a-z, 0-9 and _ only, for example food_shop") String id,
        @ToolParam(required = false, description = "Chest menus") List<Menu> menus,
        @ToolParam(required = false, description = "Native Minecraft forms, only for typed text, choices, and rewards that can be claimed once per day or week") List<Form> forms) {

    public MenuSpec {
        id = cleanId(id);
        menus = copy(menus);
        forms = copy(forms);
    }

    public enum Kind { button, player_list, ask_in_chat }
    public enum Answer { text, number, online_player }
    public enum Need { money, item, xp_levels, xp_points, currency, permission, world, region, rank, placeholder }
    public enum Do { message, broadcast, action_bar, title, sound, console_command, player_command, open_menu, back, close, teleport, server, random_reward }
    public enum Sounds { click, success, denied, pling, orb, chest_open, teleport, anvil, challenge, firework }
    public enum Field { text, long_text, yes_no, choice, number }

    public record Menu(
            @ToolParam(description = "Menu id: a-z, 0-9 and _ only, unique on the server, for example food_shop") String id,
            @ToolParam(description = "Title with & colour codes, for example &6&lFood Shop") String title,
            @ToolParam(description = "1 to 6 rows of 9 slots") Integer rows,
            @ToolParam(required = false, description = "Commands that open it, without /, for example shop") List<String> commands,
            @ToolParam(required = false, description = "Glass pane around the edge, for example BLACK_STAINED_GLASS_PANE") String border,
            @ToolParam(required = false, description = "Sound when it opens") Sounds openSound,
            @ToolParam(required = false, description = "Permission needed to open it, only when the user wants one") String permission,
            @ToolParam(description = "Everything in the menu") List<Button> buttons) {
        public Menu {
            id = cleanId(id);
            commands = cleanCommands(commands);
            permission = blank(permission);
            border = blank(border);
            buttons = copy(buttons);
        }
    }

    public record Button(
            @ToolParam(description = "Button id: a-z, 0-9 and _ only") String id,
            @ToolParam(required = false, description = "0 is top left, each row has 9. Leave out for player_list") Integer slot,
            @ToolParam(description = "button, player_list: one head per online player, ask_in_chat: closes the menu, asks a question in chat, then runs the actions with %input%") Kind kind,
            @ToolParam(description = "Real Minecraft material, for example DIAMOND. PLAYER_HEAD for player_list") String material,
            @ToolParam(description = "Name with & colour codes") String name,
            @ToolParam(required = false, description = "Description lines with & colour codes. Show prices and requirements here") List<String> lore,
            @ToolParam(required = false, description = "Shown stack size, 1 to 64") Integer amount,
            @ToolParam(required = false, description = "Enchanted shine") Boolean glow,
            @ToolParam(required = false, description = "ask_in_chat only: the question") String question,
            @ToolParam(required = false, description = "ask_in_chat only: what is accepted") Answer answer,
            @ToolParam(required = false, description = "Checked on every click. money, item, xp and currency are also taken away") List<Requirement> needs,
            @ToolParam(required = false, description = "Permission needed to see the button") String visibleWith,
            @ToolParam(required = false, description = "What a click does, in order") List<Action> actions,
            @ToolParam(required = false, description = "Only when right click must do something else") List<Action> rightClick) {
        public Button {
            id = cleanId(id);
            lore = copy(lore);
            needs = copy(needs);
            visibleWith = blank(visibleWith);
            question = blank(question);
            actions = copy(actions);
            rightClick = copy(rightClick);
        }
    }

    public record Requirement(
            @ToolParam(description = "What is needed") Need type,
            @ToolParam(required = false, description = "How much money, items, levels, points or currency") Double amount,
            @ToolParam(required = false, description = "item: material. permission: node. world, region, rank, currency: its name. placeholder: for example %player_level%") String name,
            @ToolParam(required = false, description = "placeholder only: ==, !=, >, <, >=, <= or contains") String operator,
            @ToolParam(required = false, description = "placeholder only: the value to compare with") String value) {
        public Requirement {
            name = blank(name);
        }

        boolean taken() {
            return type == Need.money || type == Need.item || type == Need.xp_levels || type == Need.xp_points || type == Need.currency;
        }
    }

    public record Action(
            @ToolParam(description = "What happens. console_command runs with full rights") Do type,
            @ToolParam(required = false, description = "message, broadcast, action_bar and title: the text. commands: without /, {player} is the player. open_menu: the id of a menu or form of this set. teleport: the world. server: its name") String value,
            @ToolParam(required = false, description = "title only: second line") String subtitle,
            @ToolParam(required = false, description = "sound only") Sounds sound,
            @ToolParam(required = false, description = "teleport only") Double x,
            @ToolParam(required = false, description = "teleport only") Double y,
            @ToolParam(required = false, description = "teleport only") Double z,
            @ToolParam(required = false, description = "random_reward only: exactly one of these is given") List<Reward> rewards) {
        public Action {
            value = blank(value);
            rewards = copy(rewards);
        }
    }

    public record Reward(
            @ToolParam(description = "Percent. All chances together are 100") Double chance,
            @ToolParam(required = false, description = "Console commands without /, for example give {player} diamond 1") List<String> commands,
            @ToolParam(required = false, description = "Message to the player") String message) {
        public Reward {
            commands = copy(commands);
        }
    }

    public record Form(
            @ToolParam(description = "Form id: a-z, 0-9 and _ only, unique on the server") String id,
            @ToolParam(description = "Title with & colour codes") String title,
            @ToolParam(required = false, description = "Commands that open it, without /") List<String> commands,
            @ToolParam(required = false, description = "Text above the fields") String text,
            @ToolParam(required = false, description = "Time between two uses, for example 1d, 12h or 1d12h. Opening the form already uses it up") String cooldown,
            @ToolParam(required = false, description = "Permission needed to open it") String permission,
            @ToolParam(required = false, description = "Fields to fill in") List<Input> inputs,
            @ToolParam(description = "At least one button") List<FormButton> buttons) {
        public Form {
            id = cleanId(id);
            commands = cleanCommands(commands);
            cooldown = blank(cooldown);
            permission = blank(permission);
            inputs = copy(inputs);
            buttons = copy(buttons);
        }
    }

    public record Input(
            @ToolParam(description = "a-z, 0-9 and _ only. Actions use the answer as %key%") String key,
            @ToolParam(description = "Kind of field") Field type,
            @ToolParam(description = "Label in front of the field") String label,
            @ToolParam(required = false, description = "choice only: the options") List<String> choices,
            @ToolParam(required = false, description = "number only: lowest value") Double min,
            @ToolParam(required = false, description = "number only: highest value") Double max) {
        public Input {
            key = cleanId(key);
            choices = copy(choices);
        }
    }

    public record FormButton(
            @ToolParam(description = "Text on the button") String label,
            @ToolParam(required = false, description = "Checked on click. money, item, xp and currency are also taken away") List<Requirement> needs,
            @ToolParam(required = false, description = "What it does, in order. Leave out for a cancel button") List<Action> actions) {
        public FormButton {
            needs = copy(needs);
            actions = copy(actions);
        }
    }

    private static <T> List<T> copy(List<T> list) {
        return list == null ? List.of() : list.stream().filter(Objects::nonNull).toList();
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static List<String> cleanCommands(List<String> commands) {
        return copy(commands).stream().map(c -> c.strip().replaceFirst("^/+", "").toLowerCase(Locale.ROOT)).filter(c -> !c.isEmpty()).distinct().toList();
    }

    /** "Épicerie du Roi" becomes "epicerie_du_roi", which is what the model meant. */
    static String cleanId(String id) {
        if (id == null) return "";
        return Normalizer.normalize(id, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
    }
}
