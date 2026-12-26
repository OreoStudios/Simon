package fr.oreostudios.simon.generation;

import fr.oreostudios.simon.generation.MenuSpec.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.*;
import org.yaml.snakeyaml.*;

/** Turns a {@link MenuSpec} into menu files, and checks what the format alone cannot tell. The same specification always gives the same bytes. */
public final class MenuBuilder {
    private static final Pattern PLACEHOLDER = Pattern.compile("%([a-z0-9_]+)%");
    private static final Pattern NODE = Pattern.compile("[A-Za-z0-9_.*-]+");

    /** @param problems empty when the menus are ready to install */
    public record Result(byte[] zip, Map<String, byte[]> files, List<String> problems) {
        public boolean valid() {
            return problems.isEmpty();
        }
    }

    public Result build(MenuSpec spec) {
        List<String> problems = new ArrayList<>();
        Map<String, byte[]> files = new TreeMap<>();
        require(problems, !spec.id().isEmpty(), "the set needs an id");
        require(problems, !spec.menus().isEmpty() || !spec.forms().isEmpty(), "there is no menu and no form");
        Set<String> ids = new HashSet<>(), commands = new HashSet<>();
        spec.menus().forEach(m -> unique(problems, ids, commands, m.id(), m.commands()));
        spec.forms().forEach(f -> unique(problems, ids, commands, f.id(), f.commands()));
        require(problems, !commands.isEmpty(), "at least one menu or form needs a command that opens it");
        for (var menu : spec.menus()) files.put(path(spec, menu.id()), yaml(menu.id(), menu(menu, ids, problems)));
        for (var form : spec.forms()) files.put(path(spec, form.id()), yaml(form.id(), form(form, ids, problems)));
        problems.addAll(new MenuLinter().check(files));
        return new Result(zip(files), files, List.copyOf(problems));
    }

    private static String path(MenuSpec spec, String id) {
        return "guis/" + spec.id() + "/" + id + ".yml";
    }

    private static void unique(List<String> problems, Set<String> ids, Set<String> commands, String id, List<String> own) {
        require(problems, !id.isEmpty(), "every menu and form needs an id");
        require(problems, ids.add(id), "the id " + id + " is used twice");
        for (String command : own) {
            require(problems, command.matches("[\\p{L}0-9_:-]+"), id + ": the command " + command + " must be one word");
            require(problems, commands.add(command), "the command " + command + " is used twice");
        }
    }

    private static Map<String, Object> menu(Menu menu, Set<String> ids, List<String> problems) {
        String at = "menu " + menu.id();
        int rows = menu.rows() == null ? 0 : menu.rows();
        require(problems, rows >= 1 && rows <= 6, at + ": rows must be 1 to 6");
        require(problems, !menu.buttons().isEmpty(), at + ": it has no buttons");
        var yaml = new LinkedHashMap<String, Object>();
        yaml.put("title", Text.legacy(menu.title(), "&8"));
        yaml.put("rows", rows);
        if (!menu.commands().isEmpty()) yaml.put("commands", menu.commands());
        if (menu.openSound() != null) yaml.put("open_sound", sound(menu.openSound()));
        permission(yaml, "open-requirements", menu.permission(), at, problems);

        var items = new LinkedHashMap<String, Object>();
        Set<Integer> free = new TreeSet<>();
        for (int slot = 0; slot < rows * 9; slot++) free.add(slot);
        Set<String> names = new HashSet<>();
        for (var button : menu.buttons()) {
            String where = at + ", button " + button.id();
            require(problems, names.add(button.id()) && !button.id().isEmpty(), where + ": every button needs its own id");
            if (button.kind() == Kind.player_list) continue;
            int slot = button.slot() == null ? -1 : button.slot();
            require(problems, slot >= 0 && slot < rows * 9, where + ": slot must be 0 to " + (rows * 9 - 1));
            require(problems, free.remove(slot) || slot < 0 || slot >= rows * 9, where + ": slot " + slot + " is used twice");
        }
        List<Integer> edge = new ArrayList<>();
        if (menu.border() != null) {
            for (int slot : free) if (slot < 9 || slot >= (rows - 1) * 9 || slot % 9 == 0 || slot % 9 == 8) edge.add(slot);
            edge.forEach(free::remove);
            if (!edge.isEmpty()) {
                var pane = new LinkedHashMap<String, Object>();
                pane.put("slots", ranges(edge));
                pane.put("material", material(menu.border()));
                pane.put("name", "&8");
                items.put("border", pane);
            }
        }
        require(problems, menu.buttons().stream().filter(b -> b.kind() == Kind.player_list).count() <= 1, at + ": use one player_list per menu");
        for (var button : menu.buttons()) {
            String key = button.id().equals("border") ? "border_button" : button.id();
            var item = button(button, at + ", button " + button.id(), ids, problems);
            if (button.kind() == Kind.player_list) {
                require(problems, !free.isEmpty(), at + ": there is no free slot left for the player_list");
                item.put("slots", ranges(new ArrayList<>(free)));
            }
            items.put(key, item);
        }
        yaml.put("items", items);
        return yaml;
    }

    private static Map<String, Object> button(Button button, String at, Set<String> ids, List<String> problems) {
        Kind kind = button.kind() == null ? Kind.button : button.kind();
        var item = new LinkedHashMap<String, Object>();
        if (kind != Kind.player_list) item.put("slot", button.slot());
        else {
            item.put("type", "DYNAMIC_PAGINATION");
            item.put("source", "ONLINE_PLAYERS");
        }
        item.put("material", kind == Kind.player_list ? "PLAYER_HEAD" : material(button.material()));
        item.put("name", Text.legacy(button.name(), "&f"));
        if (!button.lore().isEmpty()) item.put("lore", button.lore().stream().map(l -> Text.legacy(l, "&7")).toList());
        if (button.amount() != null && button.amount() != 1) {
            require(problems, button.amount() >= 1 && button.amount() <= 64, at + ": amount must be 1 to 64");
            item.put("amount", button.amount());
        }
        if (Boolean.TRUE.equals(button.glow())) item.put("glow", true);
        permission(item, "view-requirements", button.visibleWith(), at, problems);

        // What a player can type freely must never reach the console.
        Set<String> unsafe = new HashSet<>();
        if (kind == Kind.ask_in_chat) {
            Answer answer = button.answer() == null ? Answer.text : button.answer();
            item.put("type", "CHAT_INPUT");
            item.put("chat-input-type", answer.name().toUpperCase(Locale.ROOT));
            item.put("chat-prompt", Text.legacy(button.question() == null ? "Please type your answer in chat, or cancel." : button.question(), "&e"));
            if (answer != Answer.online_player) unsafe.add("input");
            require(problems, !button.actions().isEmpty(), at + ": ask_in_chat needs actions that use %input%");
            require(problems, button.needs().isEmpty(), at + ": needs are not checked for ask_in_chat. Put this button in a menu of its own that is opened by a button with these needs");
            require(problems, button.rightClick().isEmpty(), at + ": ask_in_chat has no rightClick");
        }
        if (!button.needs().isEmpty()) {
            item.put("conditions", button.needs().stream().map(n -> need(n, at, problems)).toList());
            require(problems, !button.actions().isEmpty() || !button.rightClick().isEmpty(), at + ": it has needs but no actions");
            require(problems, button.rightClick().isEmpty() || button.needs().stream().noneMatch(Requirement::taken), at
                    + ": the price is taken for left and right click alike. Make two buttons instead of using rightClick");
        }
        if (!button.actions().isEmpty()) item.put("actions", actions(button.actions(), at, ids, unsafe, problems));
        if (!button.rightClick().isEmpty()) item.put("click_actions", Map.of("RIGHT", actions(button.rightClick(), at, ids, unsafe, problems)));
        return item;
    }

    private static Map<String, Object> form(Form form, Set<String> ids, List<String> problems) {
        String at = "form " + form.id();
        var yaml = new LinkedHashMap<String, Object>();
        yaml.put("type", "DIALOG");
        yaml.put("title", Text.legacy(form.title()));
        if (!form.commands().isEmpty()) yaml.put("commands", form.commands());
        if (form.cooldown() != null) {
            require(problems, form.cooldown().matches("(\\d{1,4}[dhms]\\s*)+"), at + ": cooldown must look like 1d, 12h or 1d12h");
            yaml.put("cooldown", new LinkedHashMap<>(Map.of("duration", form.cooldown())));
        }
        permission(yaml, "open-requirements", form.permission(), at, problems);
        var dialog = new LinkedHashMap<String, Object>();
        dialog.put("type", "MULTI_ACTION");
        dialog.put("columns", form.buttons().size() == 1 ? 1 : 2);
        if (form.text() != null && !form.text().isBlank()) dialog.put("body", List.of(map("type", "TEXT", "text", Text.legacy(form.text()))));
        Set<String> unsafe = new HashSet<>(), keys = new HashSet<>();
        if (!form.inputs().isEmpty()) {
            var inputs = new LinkedHashMap<String, Object>();
            for (var input : form.inputs()) {
                String where = at + ", input " + input.key();
                require(problems, !input.key().isEmpty() && keys.add(input.key()), where + ": every input needs its own key");
                require(problems, !Set.of("player", "input").contains(input.key()), where + ": choose another key, this one has a meaning already");
                inputs.put(input.key(), input(input, where, unsafe, problems));
            }
            dialog.put("inputs", inputs);
        }
        require(problems, !form.buttons().isEmpty(), at + ": it needs at least one button");
        List<Object> buttons = new ArrayList<>();
        for (var button : form.buttons()) {
            var entry = map("label", Text.legacy(button.label()));
            if (!button.needs().isEmpty()) entry.put("conditions", button.needs().stream().map(n -> need(n, at, problems)).toList());
            if (!button.actions().isEmpty()) entry.put("actions", actions(button.actions(), at + ", button " + button.label(), ids, unsafe, problems));
            buttons.add(entry);
        }
        dialog.put("buttons", buttons);
        yaml.put("dialog", dialog);
        return yaml;
    }

    private static Map<String, Object> input(Input input, String at, Set<String> unsafe, List<String> problems) {
        Field type = input.type() == null ? Field.text : input.type();
        var yaml = new LinkedHashMap<String, Object>();
        yaml.put("type", switch (type) {
            case text -> "TEXT";
            case long_text -> "MULTILINE_TEXT";
            case yes_no -> "BOOLEAN";
            case choice -> "SINGLE_OPTION";
            case number -> "NUMBER_RANGE";
        });
        yaml.put("label", Text.legacy(input.label()));
        switch (type) {
            case text, long_text -> {
                unsafe.add(input.key());
                yaml.put("max-length", type == Field.text ? 64 : 256);
            }
            case yes_no -> yaml.put("default", false);
            case choice -> {
                require(problems, input.choices().size() >= 2, at + ": a choice needs at least two choices");
                yaml.put("options", input.choices());
            }
            case number -> {
                double min = input.min() == null ? 1 : input.min(), max = input.max() == null ? 100 : input.max();
                require(problems, min < max, at + ": min must be lower than max");
                yaml.put("min", number(min));
                yaml.put("max", number(max));
                yaml.put("step", 1);
                yaml.put("default", number(min));
            }
        }
        return yaml;
    }

    private static Map<String, Object> need(Requirement need, String at, List<String> problems) {
        boolean counted = need.taken(), named = need.type() != null && !Set.of(Need.money, Need.xp_levels, Need.xp_points).contains(need.type());
        require(problems, !counted || need.amount() != null && need.amount() > 0, at + ": " + need.type() + " needs an amount above 0");
        require(problems, !named || need.name() != null, at + ": " + need.type() + " needs a name");
        Object amount = number(need.amount() == null ? 1 : need.amount());
        if (need.type() != Need.money && need.type() != Need.currency) require(problems, amount instanceof Integer, at + ": " + need.type() + " needs a whole amount");
        return switch (need.type() == null ? Need.money : need.type()) {
            case money -> map("type", "VAULT_MONEY", "amount", amount);
            case item -> map("type", "ITEM", "material", material(need.name()), "amount", amount);
            case xp_levels -> map("type", "XP_LEVEL", "amount", amount);
            case xp_points -> map("type", "XP_POINTS", "amount", amount);
            case currency -> map("type", "OESSENTIALS_CURRENCY", "currency", need.name(), "amount", amount);
            case permission -> map("type", "PERMISSION", "permission", need.name());
            case world -> map("type", "WORLD", "world", need.name());
            case region -> map("type", "WORLDGUARD_REGION", "region", need.name());
            case rank -> map("type", "LUCKPERMS_GROUP", "group", need.name());
            case placeholder -> map("type", "PLACEHOLDER", "placeholder", need.name(), "operator",
                    need.operator() == null || need.operator().isBlank() ? "==" : need.operator().strip(), "value", need.value() == null ? "" : need.value());
        };
    }

    private static List<Object> actions(List<Action> actions, String at, Set<String> ids, Set<String> unsafe, List<String> problems) {
        List<Object> result = new ArrayList<>();
        for (var action : actions) {
            Do type = action.type() == null ? Do.message : action.type();
            String value = action.value() == null ? "" : action.value();
            if (!Set.of(Do.sound, Do.back, Do.close, Do.random_reward).contains(type)) require(problems, !value.isEmpty(), at + ": " + type + " needs a value");
            if (type == Do.open_menu) require(problems, ids.contains(MenuSpec.cleanId(value)), at + ": open_menu " + value + " is not a menu or form of this set");
            if (type == Do.console_command) safe(value, unsafe, at, problems);
            result.add(switch (type) {
                case message -> map("type", "PLAYER_MESSAGE", "message", Text.legacy(value));
                case broadcast -> map("type", "BROADCAST", "message", Text.legacy(value));
                case action_bar -> map("type", "ACTION_BAR", "message", Text.legacy(value));
                case title -> map("type", "TITLE", "title", Text.legacy(value), "subtitle", Text.legacy(action.subtitle()));
                case sound -> map("type", "SOUND", "sound", sound(action.sound() == null ? Sounds.click : action.sound()));
                case console_command -> map("type", "CONSOLE_COMMAND", "command", command(value));
                case player_command -> map("type", "PLAYER_COMMAND", "command", command(value));
                case open_menu -> map("type", "OPEN_GUI", "gui", MenuSpec.cleanId(value));
                case back -> map("type", "BACK");
                case close -> map("type", "CLOSE_INVENTORY");
                case teleport -> {
                    require(problems, action.x() != null && action.y() != null && action.z() != null, at + ": teleport needs x, y and z");
                    yield map("type", "TELEPORT", "world", value, "x", or0(action.x()), "y", or0(action.y()), "z", or0(action.z()));
                }
                case server -> map("type", "SERVER_CONNECT", "server", value);
                case random_reward -> {
                    double sum = action.rewards().stream().mapToDouble(r -> or0(r.chance())).sum();
                    require(problems, !action.rewards().isEmpty() && Math.abs(sum - 100) < 0.01, at + ": the chances of random_reward must add up to 100, not " + number(sum));
                    yield map("type", "CHANCE_REWARD", "rewards", action.rewards().stream().map(reward -> {
                        reward.commands().forEach(c -> safe(c, unsafe, at, problems));
                        var entry = map("chance", number(or0(reward.chance())), "commands", reward.commands().stream().map(MenuBuilder::command).toList());
                        if (reward.message() != null && !reward.message().isBlank()) entry.put("messages", List.of(Text.legacy(reward.message())));
                        return entry;
                    }).toList());
                }
            });
        }
        return result;
    }

    private static void safe(String command, Set<String> unsafe, String at, List<String> problems) {
        PLACEHOLDER.matcher(command).results().map(m -> m.group(1)).filter(unsafe::contains).distinct().forEach(key -> problems.add(at
                + ": %" + key + "% is typed by players and must not be used in a console command. Use player_command, a choice, or online_player"));
    }

    private static void permission(Map<String, Object> yaml, String key, String node, String at, List<String> problems) {
        if (node == null) return;
        require(problems, NODE.matcher(node).matches(), at + ": " + node + " is not a permission node");
        yaml.put(key, List.of(map("type", "PERMISSION", "permission", node)));
    }

    private static String sound(Sounds sound) {
        return switch (sound) {
            case click -> "UI_BUTTON_CLICK";
            case success -> "ENTITY_PLAYER_LEVELUP";
            case denied -> "ENTITY_VILLAGER_NO";
            case pling -> "BLOCK_NOTE_BLOCK_PLING";
            case orb -> "ENTITY_EXPERIENCE_ORB_PICKUP";
            case chest_open -> "BLOCK_CHEST_OPEN";
            case teleport -> "ENTITY_ENDERMAN_TELEPORT";
            case anvil -> "BLOCK_ANVIL_USE";
            case challenge -> "UI_TOAST_CHALLENGE_COMPLETE";
            case firework -> "ENTITY_FIREWORK_ROCKET_LAUNCH";
        };
    }

    private static String material(String name) {
        return name == null ? "" : name.strip().toUpperCase(Locale.ROOT).replaceFirst("^MINECRAFT:", "").replace(' ', '_');
    }

    private static String command(String value) {
        return value.strip().replaceFirst("^/+", "").replaceAll("[\\r\\n]+", " ");
    }

    private static double or0(Double value) {
        return value == null ? 0 : value;
    }

    private static Object number(double value) {
        return value == Math.rint(value) && Math.abs(value) < Integer.MAX_VALUE ? (Object) (int) value : (Object) value;
    }

    private static Map<String, Object> map(Object... pairs) {
        var result = new LinkedHashMap<String, Object>();
        for (int i = 0; i < pairs.length; i += 2) result.put((String) pairs[i], pairs[i + 1]);
        return result;
    }

    /** 0, 1, 2, 5 becomes "0-2,5". */
    private static String ranges(List<Integer> slots) {
        List<String> parts = new ArrayList<>();
        for (int i = 0, end; i < slots.size(); i = end + 1) {
            end = i;
            while (end + 1 < slots.size() && slots.get(end + 1) == slots.get(end) + 1) end++;
            parts.add(end == i ? String.valueOf(slots.get(i)) : slots.get(i) + "-" + slots.get(end));
        }
        return String.join(",", parts);
    }

    private static void require(List<String> problems, boolean condition, String message) {
        if (!condition) problems.add(message);
    }

    private static byte[] yaml(String id, Map<String, Object> content) {
        var options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setAllowUnicode(true);
        options.setWidth(400);
        options.setIndent(2);
        // A list that is used twice must not turn into an alias.
        var representer = new org.yaml.snakeyaml.representer.Representer(options);
        return new Yaml(representer, options).dump(Map.of(id, plain(content))).getBytes(StandardCharsets.UTF_8);
    }

    private static Object plain(Object value) {
        if (value instanceof Map<?, ?> map) {
            var copy = new LinkedHashMap<Object, Object>();
            map.forEach((k, v) -> copy.put(k, plain(v)));
            return copy;
        }
        return value instanceof List<?> list ? new ArrayList<>(list.stream().map(MenuBuilder::plain).toList()) : value;
    }

    private static byte[] zip(Map<String, byte[]> files) {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            for (var file : files.entrySet()) {
                var entry = new ZipEntry(file.getKey());
                entry.setTimeLocal(java.time.LocalDateTime.of(2000, 1, 1, 0, 0));
                zip.putNextEntry(entry);
                zip.write(file.getValue());
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }
}
