package fr.oreostudios.simon.generation;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.*;
import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * Checks menu files against what SmartMenus 4.0 really reads. Most mistakes are silent there: an unknown condition is dropped
 * and the button becomes free, an action written as text does nothing. So each problem says what would happen and how to fix it.
 */
public final class MenuLinter {
    private static final int MAX_ARCHIVE = 5 * 1024 * 1024, MAX_CONTENT = 20 * 1024 * 1024, MAX_FILES = 1000, MAX_YAML = 1024 * 1024, MAX_PROBLEMS = 60;
    private static final Set<String> MENU_MARKS = Set.of("title", "rows", "items", "commands", "inventory-type", "inventory_type", "animations", "dialog", "type");
    private static final Set<String> MENU_KEYS = Set.of("title", "rows", "items", "commands", "npc_id", "inventory-type", "inventory_type", "fill", "args",
            "use_bottom_inventory", "use-bottom-inventory", "bottom_inventory_mode", "patterns", "bottom_items", "bottom-items", "auto-convert", "auto_convert",
            "bedrock", "type", "dialog", "open-requirements", "open-actions", "close-actions", "open_sound", "open-sound", "cooldown", "open-cooldown", "animations");
    private static final Set<String> ELSE_KEYS = Set.of("material", "name", "lore", "close", "glow", "item_flags", "actions", "click_actions", "item_type",
            "item_id", "custom_model_data", "update", "amount", "view-requirements", "else-item");
    private static final Set<String> ITEM_KEYS = union(ELSE_KEYS, Set.of("slot", "slots", "commands", "price", "requirement", "conditions", "type", "chat-input-type",
            "chat-prompt", "chat-cancel-word", "enchantments", "update-interval", "is-permanent", "permanent", "source", "take-item", "take_item", "give-item",
            "give_item", "on-place", "remove-on-place", "cooldown"));
    /** What each action needs. CLOSE_INVENTORY and BACK need nothing. */
    private static final Map<String, List<String>> ACTIONS = Map.ofEntries(
            Map.entry("PLAYER_MESSAGE", List.of("message")), Map.entry("BROADCAST", List.of("message")), Map.entry("ACTION_BAR", List.of("message")),
            Map.entry("TITLE", List.of("title")), Map.entry("SOUND", List.of("sound")), Map.entry("BROADCAST_SOUND", List.of("sound")),
            Map.entry("TELEPORT", List.of("world", "x", "y", "z")), Map.entry("CONSOLE_COMMAND", List.of("command")), Map.entry("PLAYER_COMMAND", List.of("command")),
            Map.entry("RANDOM_CONSOLE_COMMAND", List.of("commands")), Map.entry("RANDOM_PLAYER_COMMAND", List.of("commands")),
            Map.entry("CHANCE_REWARD", List.of("rewards")), Map.entry("OPEN_INVENTORY", List.of("inventory")), Map.entry("OPEN_GUI", List.of("gui|inventory")),
            Map.entry("CLOSE_INVENTORY", List.of()), Map.entry("OPEN_BEDROCK_FORM", List.of("inventory|gui")), Map.entry("OPEN_BEDROCK_DIALOGUE", List.of("inventory|gui")),
            Map.entry("BACK", List.of()), Map.entry("SERVER_CONNECT", List.of("server")), Map.entry("SCRIPT", List.of("script")));
    private static final Map<String, List<String>> CONDITIONS = conditions();
    private static final Set<String> TYPES = Set.of("NONE", "DYNAMIC_PAGINATION", "INPUT", "CHAT_INPUT");
    private static final Map<String, String> DEAD_TYPES = Map.of("INVENTORY", "Use the action type: OPEN_GUI with gui: <menu id>", "BACK", "Use the action type: BACK",
            "HOME", "Use the action type: OPEN_GUI with the id of your main menu", "MAIN_MENU", "Use the action type: OPEN_GUI with the id of your main menu",
            "NEXT", "Make one menu per page and use the action type: OPEN_GUI", "PREVIOUS", "Make one menu per page and use the action type: OPEN_GUI",
            "JUMP", "Make one menu per page and use the action type: OPEN_GUI", "PAGINATION", "Make one menu per page and use the action type: OPEN_GUI",
            "SWITCH", "Use view-requirements with an else-item to show different states");
    private static final Set<String> SOURCES = Set.of("ONLINE_PLAYERS", "WORLDS", "PLAYER_INVENTORY", "PLAYER_ENDERCHEST", "PERMISSION_GROUPS");
    private static final Set<String> CLICKS = Set.of("ANY", "LEGACY", "LEFT", "SHIFT_LEFT", "RIGHT", "SHIFT_RIGHT", "WINDOW_BORDER_LEFT", "WINDOW_BORDER_RIGHT",
            "MIDDLE", "NUMBER_KEY", "DOUBLE_CLICK", "DROP", "CONTROL_DROP", "CREATIVE", "SWAP_OFFHAND", "UNKNOWN");
    private static final Set<String> OPERATORS = Set.of("==", "equals", "!=", "not_equals", "contains", ">", "<", ">=", "<=");
    private static final Pattern SOUND = Pattern.compile("(?:AMBIENT|BLOCK|ENCHANT|ENTITY|EVENT|INTENTIONALLY|ITEM|MUSIC|PARTICLE|UI|WEATHER)_[A-Z0-9_]+");
    private static final Set<String> MATERIALS = materials();

    private static Map<String, List<String>> conditions() {
        var result = new HashMap<String, List<String>>();
        needs(result, "amount", "VAULT_MONEY", "MONEY", "XP_LEVEL", "LEVEL", "XP_POINTS", "XP");
        needs(result, "currency amount", "OESSENTIALS_CURRENCY", "OREO_CURRENCY", "CURRENCY");
        needs(result, "warp", "OESSENTIALS_WARPS", "OESSENTIALS_WARP", "OREO_WARPS", "OREO_WARP", "WARPS", "WARP", "OESSENTIALS_WARPS_LOCATION",
                "OESSENTIALS_WARP_LOCATION", "OREO_WARPS_LOCATION", "OREO_WARP_LOCATION", "WARP_LOCATION", "AT_WARP");
        needs(result, "material", "ITEM");
        needs(result, "material custom_model_data", "ITEM_CUSTOM_MODEL");
        needs(result, "item_id", "ITEMSADDER", "NEXO");
        needs(result, "permission", "PERMISSION");
        needs(result, "region", "WORLDGUARD_REGION", "REGION");
        needs(result, "placeholder value", "PLACEHOLDER", "PLACEHOLDER_EQUALS", "PLACEHOLDER_CONTAINS", "PLACEHOLDER_GREATER_THAN", "PLACEHOLDER_LESS_THAN");
        needs(result, "weather", "WEATHER");
        needs(result, "world|worlds", "WORLD");
        needs(result, "group", "LUCKPERMS_GROUP", "LUCKPERMS_RANK", "LUCKPERMS", "GROUP", "RANK");
        needs(result, "npc_id", "MODELED_NPC", "NPC", "NEAR_NPC");
        needs(result, "expression", "EXPRESSION");
        needs(result, "script|expression", "SCRIPT");
        return Map.copyOf(result);
    }

    private static void needs(Map<String, List<String>> target, String fields, String... types) {
        for (String type : types) target.put(type, List.of(fields.split(" ")));
    }

    /** A single YAML file, or a ZIP of them. Nothing touches the disk. */
    public List<String> check(byte[] upload) {
        if (upload.length > MAX_ARCHIVE) return List.of("The file is larger than 5 MiB.");
        if (upload.length < 4 || upload[0] != 'P' || upload[1] != 'K') return check(Map.of("menu.yml", upload));
        Map<String, byte[]> files = new TreeMap<>();
        int total = 0, count = 0;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(upload), StandardCharsets.UTF_8)) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                if (++count > MAX_FILES) return List.of("The archive holds more than " + MAX_FILES + " files.");
                byte[] content = zip.readNBytes(MAX_CONTENT - total + 1);
                total += content.length;
                if (total > MAX_CONTENT) return List.of("The unpacked archive is larger than 20 MiB.");
                if (!entry.isDirectory()) files.put(entry.getName(), content);
            }
        } catch (IOException | IllegalArgumentException e) {
            return List.of("This is not a readable ZIP archive.");
        }
        return check(files);
    }

    /** With a guis folder only the files in it are menus, otherwise all YAML files are. */
    public List<String> check(Map<String, byte[]> files) {
        var problems = new LinkedHashSet<String>();
        var menus = new TreeMap<>(files);
        menus.keySet().removeIf(name -> !name.matches("(?i).*\\.ya?ml"));
        if (menus.keySet().stream().anyMatch(MenuLinter::inGuis)) menus.keySet().removeIf(name -> !inGuis(name));
        if (menus.isEmpty()) return List.of("There is no .yml menu file.");
        Map<String, String> ids = new HashMap<>();
        menus.forEach((path, content) -> {
            Map<String, Object> document;
            try {
                document = parse(content);
            } catch (RuntimeException e) {
                problems.add(path + ": invalid YAML, " + reason(e));
                return;
            }
            var root = document.get("guis") instanceof Map<?, ?> ? section(document, "guis") : document;
            int found = 0;
            for (String id : root.keySet()) {
                if (!(root.get(id) instanceof Map<?, ?>)) continue;
                var menu = section(root, id);
                if (Collections.disjoint(menu.keySet(), MENU_MARKS)) continue;
                found++;
                String other = ids.putIfAbsent(id, path);
                var context = new Context(menus.size() == 1 ? id : path + " (" + id + ")", problems);
                context.require(other == null, "the menu id is already used in " + other + ", only the last one is loaded");
                menu(menu, context);
            }
            if (found == 0) problems.add(path + ": no menu found. The first line must be the menu id, for example `my_shop:`, with title, rows and items indented below it"
                    + (document.containsKey("items") || document.containsKey("title") ? ". Here title or items stand at the top level" : ""));
        });
        return problems.stream().limit(MAX_PROBLEMS).toList();
    }

    private static boolean inGuis(String name) {
        return name.startsWith("guis/") || name.contains("/guis/");
    }

    private record Context(String at, Set<String> problems) {
        void require(boolean condition, String message) {
            if (!condition) problems.add(at + ": " + message);
        }

        Context in(String part) {
            return new Context(at + " > " + part, problems);
        }
    }

    private static void menu(Map<String, Object> menu, Context c) {
        unknown(menu, MENU_KEYS, c);
        boolean dialog = "DIALOG".equalsIgnoreCase(String.valueOf(menu.get("type"))) || menu.get("dialog") instanceof Map<?, ?>;
        c.require(!menu.containsKey("args"), "args has no effect, a menu command only accepts the name of an online player. Ask for a value with a dialog or a CHAT_INPUT button");
        conditions(menu, "open-requirements", c);
        actions(menu.get("open-actions"), c.in("open-actions"));
        actions(menu.get("close-actions"), c.in("close-actions"));
        cooldown(menu, "cooldown", c);
        cooldown(menu, "open-cooldown", c);
        for (String key : List.of("open_sound", "open-sound"))
            if (menu.containsKey(key)) sound(menu.get(key) instanceof Map<?, ?> ? section(menu, key).get("sound") : menu.get(key), c.in(key));
        if (dialog) {
            dialog(section(menu, "dialog"), c.in("dialog"));
            c.require(!menu.containsKey("items"), "a dialog has no items, they are never shown");
            return;
        }
        text(menu.get("title"), "title", c);
        int size = 9;
        if (menu.containsKey("rows")) {
            c.require(menu.get("rows") instanceof Integer r && r >= 1 && r <= 6, "rows must be a whole number from 1 to 6");
            if (menu.get("rows") instanceof Integer r) size = Math.clamp(r, 1, 6) * 9;
        } else c.require(menu.containsKey("inventory-type") || menu.containsKey("inventory_type"), "rows is missing, the menu gets a single row");
        if (menu.containsKey("inventory-type") || menu.containsKey("inventory_type")) size = 54;
        c.require(!(menu.containsKey("items") && !(menu.get("items") instanceof Map<?, ?>)), "items must be a mapping of button names, not a list");
        items(section(menu, "items"), size, menu.containsKey("patterns"), c);
        for (String key : List.of("bottom_items", "bottom-items")) {
            items(section(menu, key), 36, false, c.in(key));
            c.require(!menu.containsKey(key) || Boolean.TRUE.equals(menu.getOrDefault("use_bottom_inventory", menu.get("use-bottom-inventory"))),
                    key + " are only shown with use_bottom_inventory: true");
        }
        if (menu.get("fill") instanceof Map<?, ?>) item(section(menu, "fill"), true, c.in("fill"));
        section(menu, "animations").forEach((name, value) -> {
            var at = c.in("animation " + name);
            var frames = value instanceof Map<?, ?> animation && animation.get("frames") instanceof List<?> list ? list : List.of();
            at.require(!frames.isEmpty(), "it needs a list of frames");
            for (Object frame : frames)
                if (frame instanceof Map<?, ?> f && f.get("slots") instanceof Map<?, ?> slots) slots.forEach((slot, item) -> {
                    if (item instanceof Map<?, ?> i) item(strings(i), true, at.in("slots " + slot));
                });
        });
    }

    private static void items(Map<String, Object> items, int size, boolean patterns, Context c) {
        Map<Integer, String> clickable = new HashMap<>();
        items.forEach((name, value) -> {
            var at = c.in(name);
            if (!(value instanceof Map<?, ?> raw)) {
                at.require(false, "expected material, name and so on indented below the button name");
                return;
            }
            var item = strings(raw);
            Object where = item.containsKey("slot") ? item.get("slot") : item.containsKey("slots") ? item.get("slots") : name;
            var slots = slots(where);
            at.require(!slots.isEmpty() || patterns && !item.containsKey("material"), "it has no valid slot. Use slot: 13, or slots: [0-8, 45]");
            for (int slot : slots) {
                at.require(slot < size, "slot " + slot + " is outside, the last slot is " + (size - 1));
                String before = clickable.get(slot);
                at.require(before == null, "slot " + slot + " is already used by " + before + ", which disappears");
                if (acts(item)) clickable.put(slot, name);
            }
            item(item, false, at);
        });
    }

    private static boolean acts(Map<String, Object> item) {
        return item.containsKey("actions") || item.containsKey("click_actions") || item.containsKey("commands");
    }

    /** @param limited an else-item, the fill item or an animation frame, which know fewer keys */
    private static void item(Map<String, Object> item, boolean limited, Context c) {
        unknown(item, ITEM_KEYS, c);
        if (limited)
            for (String key : List.of("commands", "conditions", "price", "requirement"))
                c.require(!item.containsKey(key), key + " is ignored here" + (key.equals("commands") ? ", use actions" : ""));
        String type = String.valueOf(item.getOrDefault("type", "NONE")).toUpperCase(Locale.ROOT).replace('-', '_');
        if (DEAD_TYPES.containsKey(type)) c.require(acts(item), "SmartMenus 4.0 does nothing for a button of type " + type + ". " + DEAD_TYPES.get(type));
        else c.require(TYPES.contains(type), "unknown button type " + type + ", leave type out for a normal button");
        boolean dynamic = type.equals("DYNAMIC_PAGINATION");
        if (dynamic) c.require(SOURCES.contains(String.valueOf(item.get("source")).toUpperCase(Locale.ROOT)), "source must be one of " + new TreeSet<>(SOURCES));
        material(item, dynamic, c);
        text(item.get("name"), "name", c);
        c.require(!item.containsKey("lore") || item.get("lore") instanceof List<?>, "lore must be a list of lines that start with -");
        if (item.get("lore") instanceof List<?> lore) lore.forEach(line -> text(line, "lore", c));
        conditions(item, "conditions", c);
        conditions(item, "view-requirements", c);
        c.require(!type.equals("CHAT_INPUT") || !item.containsKey("conditions"), "conditions are not checked for CHAT_INPUT, so it is free for everybody");
        c.require(type.equals("INPUT") || !item.containsKey("cooldown"), "cooldown only works on a whole menu or on an INPUT slot, a normal button ignores it. For a daily reward use a dialog with a cooldown");
        c.require(!(item.containsKey("conditions") && (item.containsKey("price") || item.containsKey("requirement"))), "price and requirement are ignored when there are conditions. Use a VAULT_MONEY or PERMISSION condition");
        c.require(!(item.containsKey("commands") && (item.containsKey("actions") || item.get("click_actions") instanceof Map<?, ?> m && strings(m).containsKey("ANY"))),
                "commands are ignored when there are actions. Use actions of type CONSOLE_COMMAND");
        c.require(!item.containsKey("commands") || item.get("commands") instanceof List<?>, "commands must be a list");
        actions(item.get("actions"), c);
        c.require(!item.containsKey("click_actions") || item.get("click_actions") instanceof Map<?, ?>, "click_actions must hold click types such as LEFT and RIGHT");
        section(item, "click_actions").forEach((click, actions) -> {
            c.require(CLICKS.contains(click.toUpperCase(Locale.ROOT)), "unknown click type " + click);
            actions(actions, c.in(click));
        });
        if (item.get("on-place") instanceof List<?> place) actions(place.stream().filter(a -> !(a instanceof String)).toList(), c.in("on-place"));
        if (item.get("else-item") instanceof Map<?, ?>) {
            c.require(item.containsKey("view-requirements"), "else-item is only shown when view-requirements fail, and there are none");
            item(section(item, "else-item"), true, c.in("else-item"));
        }
    }

    private static void material(Map<String, Object> item, boolean dynamic, Context c) {
        String kind = String.valueOf(item.getOrDefault("item_type", "vanilla")).toLowerCase(Locale.ROOT);
        if (!item.containsKey("material")) {
            c.require(!kind.equals("vanilla"), "material is missing, the button becomes STONE");
            return;
        }
        if (Set.of("itemsadder", "nexo").contains(kind)) c.require(!item.containsKey("item_id") || item.get("item_id").equals(item.get("material")),
                "for " + kind + " items SmartMenus 4.0 looks up material, not item_id. Write material: \"" + item.get("item_id") + "\"");
        if (kind.equals("vanilla")) material(String.valueOf(item.get("material")), dynamic, c);
    }

    private static void material(String name, boolean dynamic, Context c) {
        if (name.toLowerCase(Locale.ROOT).startsWith("hdb:") || dynamic && (name.equalsIgnoreCase("AUTO") || name.contains("%"))) return;
        String material = name.strip().replaceFirst("(?i)^minecraft:", "").toUpperCase(Locale.ROOT).replaceAll("\\s+", "_").replaceAll("\\W", "");
        if (MATERIALS.contains(material) || material.equals("AIR")) return;
        String last = material.substring(material.lastIndexOf('_') + 1);
        var similar = MATERIALS.stream().filter(m -> !last.isEmpty() && (m.equals(last) || m.endsWith("_" + last))).sorted().limit(5).toList();
        c.require(false, name + " is not a Minecraft item material" + (similar.isEmpty() ? "" : ", for example use " + String.join(", ", similar)));
    }

    private static void actions(Object value, Context c) {
        if (value == null) return;
        if (!(value instanceof List<?> actions)) {
            c.require(false, "actions must be a list, each entry starting with - type:");
            return;
        }
        for (Object entry : actions) {
            if (!(entry instanceof Map<?, ?> raw)) {
                c.require(false, "the action \"" + shorten(entry) + "\" is written as text and does nothing. " + rewrite(String.valueOf(entry)));
                continue;
            }
            var action = strings(raw);
            if (!action.containsKey("type")) {
                c.require(false, "an action without type does nothing");
                continue;
            }
            String type = String.valueOf(action.get("type")).toUpperCase(Locale.ROOT);
            var fields = ACTIONS.get(type);
            c.require(fields != null, "unknown action type " + type + ", it does nothing unless another plugin adds it. SmartMenus knows " + new TreeSet<>(ACTIONS.keySet()));
            if (fields == null) continue;
            missing(action, fields, "action " + type, c);
            for (String key : List.of("message", "title", "subtitle")) text(action.get(key), type, c);
            if (type.endsWith("SOUND")) sound(action.get("sound"), c);
            if (type.equals("CHANCE_REWARD")) rewards(action.get("rewards"), c);
        }
    }

    private static void rewards(Object value, Context c) {
        double sum = 0;
        for (Object entry : value instanceof List<?> list ? list : List.of()) {
            boolean valid = entry instanceof Map<?, ?> reward && reward.get("chance") instanceof Number;
            c.require(valid, "each reward needs a chance and a list of commands or messages");
            if (!valid) continue;
            var reward = strings((Map<?, ?>) entry);
            sum += ((Number) reward.get("chance")).doubleValue();
            for (String key : List.of("commands", "messages"))
                c.require(!reward.containsKey(key) || reward.get(key) instanceof List<?>, key + " of a reward must be a list, otherwise nothing is given");
        }
        c.require(sum <= 100.01, "the chances add up to " + sum + ", everything above 100 is never given");
    }

    private static String rewrite(String text) {
        var match = Pattern.compile("^\\[(\\w+)]\\s*(.*)$").matcher(text.strip());
        if (!match.matches()) return "Write it as - type: CONSOLE_COMMAND and command: below it";
        String rest = shorten(match.group(2));
        return switch (match.group(1).toLowerCase(Locale.ROOT)) {
            case "console" -> "Write - type: CONSOLE_COMMAND with command: \"" + rest + "\"";
            case "player" -> "Write - type: PLAYER_COMMAND with command: \"" + rest + "\"";
            case "message" -> "Write - type: PLAYER_MESSAGE with message: \"" + rest + "\"";
            case "close" -> "Write - type: CLOSE_INVENTORY";
            case "sound" -> "Write - type: SOUND with sound: " + rest;
            case "openguimenu", "open", "opengui" -> "Write - type: OPEN_GUI with gui: " + rest;
            default -> "Write it with type: and the fields of that type";
        };
    }

    private static void conditions(Map<String, Object> source, String key, Context c) {
        if (!source.containsKey(key)) return;
        if (!(source.get(key) instanceof List<?> conditions)) {
            c.require(false, key + " must be a list, each entry starting with - type:. Now it is ignored and nothing is checked");
            return;
        }
        for (Object entry : conditions) {
            String type = entry instanceof Map<?, ?> map ? String.valueOf(map.get("type")).toUpperCase(Locale.ROOT) : "";
            if (type.isEmpty()) {
                c.require(false, "\"" + shorten(entry) + "\" in " + key + " is written as text and is not checked. Each entry needs type:");
                continue;
            }
            var condition = strings((Map<?, ?>) entry);
            var fields = CONDITIONS.get(type);
            c.require(fields != null, "unknown condition type " + type + " in " + key + ", it is dropped and not checked unless another plugin adds it. SmartMenus knows, for example, "
                    + "VAULT_MONEY, ITEM, XP_LEVEL, PERMISSION, PLACEHOLDER, WORLD, WORLDGUARD_REGION and LUCKPERMS_GROUP");
            if (fields == null) continue;
            missing(condition, fields, "condition " + type, c);
            if (type.equals("PERMISSION") && condition.containsKey("value")) c.require(condition.containsKey("permission"), "a PERMISSION condition reads permission:, not value:");
            for (String message : List.of("deny-message", "deny_message"))
                c.require(!condition.containsKey(message), message + " is not read. Only PLACEHOLDER, AT_WARP and LUCKPERMS_GROUP accept error_message, other texts are in lang.yml");
            if (type.equals("PLACEHOLDER") && condition.containsKey("operator"))
                c.require(OPERATORS.contains(String.valueOf(condition.get("operator")).toLowerCase(Locale.ROOT)), "unknown operator " + condition.get("operator") + ", the condition always fails. Use one of " + new TreeSet<>(OPERATORS));
            if (type.startsWith("ITEM") && !type.equals("ITEMSADDER") && condition.containsKey("material")) material(String.valueOf(condition.get("material")), false, c);
            if (condition.containsKey("amount")) c.require(condition.get("amount") instanceof Number n && n.doubleValue() >= 0, "the amount of " + type + " must be a number, otherwise it counts as 0");
        }
    }

    private static void missing(Map<String, Object> source, List<String> fields, String what, Context c) {
        for (String field : fields)
            c.require(Arrays.stream(field.split("\\|")).anyMatch(source::containsKey), what + " needs " + field.replace("|", ": or ") + ":");
    }

    private static void dialog(Map<String, Object> dialog, Context c) {
        c.require(!dialog.isEmpty(), "type: DIALOG needs a dialog: block");
        String type = String.valueOf(dialog.getOrDefault("type", "MULTI_ACTION")).toUpperCase(Locale.ROOT);
        c.require(Set.of("MULTI_ACTION", "CONFIRMATION").contains(type), "type must be MULTI_ACTION or CONFIRMATION");
        if (dialog.containsKey("columns")) c.require(dialog.get("columns") instanceof Integer n && n >= 1 && n <= 10, "columns must be 1 to 10");
        for (Object entry : dialog.get("body") instanceof List<?> list ? list : List.of()) {
            if (!(entry instanceof Map<?, ?> body)) continue;
            String kind = String.valueOf(strings(body).getOrDefault("type", "TEXT")).toUpperCase(Locale.ROOT);
            c.require(Set.of("TEXT", "ITEM").contains(kind), "unknown body type " + kind + ", use TEXT or ITEM");
            if (kind.equals("ITEM")) material(String.valueOf(body.get("material")), false, c);
        }
        Set<String> keys = new HashSet<>();
        for (var input : entries(dialog, "inputs")) {
            String key = String.valueOf(input.get("key")), kind = String.valueOf(input.getOrDefault("type", "TEXT")).toUpperCase(Locale.ROOT);
            var at = c.in("input " + key);
            at.require(key.matches("[A-Za-z0-9_.-]{1,64}") && keys.add(key), "the key must be unique and use letters, digits, _, . and -");
            at.require(Set.of("TEXT", "MULTILINE_TEXT", "BOOLEAN", "SINGLE_OPTION", "NUMBER_RANGE", "INPUT", "TOGGLE", "DROPDOWN", "SLIDER", "STEP_SLIDER").contains(kind),
                    "unknown input type " + kind + ", use TEXT, MULTILINE_TEXT, BOOLEAN, SINGLE_OPTION or NUMBER_RANGE");
            if (Set.of("SINGLE_OPTION", "DROPDOWN").contains(kind)) at.require(input.get("options") instanceof List<?> o && !o.isEmpty(), "options must be a list");
            if (Set.of("NUMBER_RANGE", "SLIDER").contains(kind) && input.get("min") instanceof Number min && input.get("max") instanceof Number max)
                at.require(min.doubleValue() < max.doubleValue() && (!(input.get("default") instanceof Number d) || d.doubleValue() >= min.doubleValue()
                        && d.doubleValue() <= max.doubleValue()), "min must be lower than max, and default between them");
            if (input.get("max-length") instanceof Number length) at.require(length.intValue() <= 4096, "max-length must be at most 4096");
        }
        var buttons = entries(dialog, "buttons");
        c.require(type.equals("CONFIRMATION") ? buttons.size() == 2 : !buttons.isEmpty(), type.equals("CONFIRMATION") ? "CONFIRMATION needs exactly two buttons" : "it needs at least one button");
        for (var button : buttons) {
            var at = c.in("button " + shorten(button.getOrDefault("label", button.getOrDefault("text", button.get("key")))));
            conditions(button, "conditions", at);
            actions(button.get("actions"), at);
        }
    }

    /** Inputs and buttons are either a list or a mapping by key. */
    private static List<Map<String, Object>> entries(Map<String, Object> source, String key) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (source.get(key) instanceof List<?> list) list.forEach(e -> {
            if (e instanceof Map<?, ?> map) result.add(strings(map));
        });
        section(source, key).forEach((name, value) -> {
            var entry = value instanceof Map<?, ?> map ? strings(map) : new LinkedHashMap<String, Object>();
            entry.putIfAbsent("key", name);
            result.add(entry);
        });
        return result;
    }

    private static void cooldown(Map<String, Object> source, String key, Context c) {
        if (!source.containsKey(key)) return;
        var cooldown = section(source, key);
        c.require(!cooldown.isEmpty(), key + " must hold duration: \"1d\" or days, hours, minutes or seconds");
        if (cooldown.containsKey("duration"))
            c.require(String.valueOf(cooldown.get("duration")).toLowerCase(Locale.ROOT).matches("\\s*(\\d+|(\\d+\\s*[smhd]\\s*)+)"), "the duration of " + key + " must look like 30s, 12h or 1d12h");
    }

    private static void sound(Object value, Context c) {
        if (value == null || String.valueOf(value).contains("%")) return;
        c.require(SOUND.matcher(String.valueOf(value).toUpperCase(Locale.ROOT)).matches(), value + " is not a sound name. Write it like UI_BUTTON_CLICK, not like ui.button.click");
    }

    private static void text(Object value, String what, Context c) {
        if (value instanceof String text) c.require(!Text.hasTags(text), "the " + what + " \"" + shorten(text) + "\" uses <colour> tags, which chest menus show as text. Write \"" + shorten(Text.legacy(text)) + "\"");
    }

    private static void unknown(Map<String, Object> source, Set<String> known, Context c) {
        for (String key : source.keySet())
            if (!known.contains(key)) {
                String similar = known.stream().filter(k -> k.replaceAll("[-_]", "").equalsIgnoreCase(key.replaceAll("[-_]", ""))).findFirst().orElse(null);
                c.require(false, "SmartMenus 4.0 does not read " + key + (similar == null ? "" : ", write " + similar));
            }
    }

    private static List<Integer> slots(Object value) {
        List<Integer> result = new ArrayList<>();
        if (value instanceof List<?> list) list.forEach(v -> result.addAll(slots(v)));
        else for (String part : String.valueOf(value).split(",")) {
            String token = part.strip();
            if (token.matches("\\d{1,3}\\s*-\\s*\\d{1,3}")) {
                String[] ends = token.split("\\s*-\\s*");
                int from = Integer.parseInt(ends[0]), to = Integer.parseInt(ends[1]);
                for (int slot = Math.min(from, to); slot <= Math.max(from, to); slot++) result.add(slot);
            } else if (token.matches("\\d{1,3}")) result.add(Integer.parseInt(token));
        }
        return result.stream().distinct().toList();
    }

    private static String shorten(Object value) {
        String text = String.valueOf(value);
        return text.length() <= 60 ? text : text.substring(0, 57) + "...";
    }

    private static Map<String, Object> section(Map<String, Object> source, String key) {
        return source.get(key) instanceof Map<?, ?> map ? strings(map) : new LinkedHashMap<>();
    }

    private static Map<String, Object> strings(Map<?, ?> map) {
        var result = new LinkedHashMap<String, Object>();
        map.forEach((k, v) -> result.put(String.valueOf(k), v));
        return result;
    }

    private static Map<String, Object> parse(byte[] content) {
        if (content.length > MAX_YAML) throw new IllegalArgumentException("the file is larger than 1 MiB");
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(50);
        options.setNestingDepthLimit(50);
        options.setCodePointLimit(MAX_YAML);
        Object loaded = new Yaml(new SafeConstructor(options)).load(new String(content, StandardCharsets.UTF_8));
        if (!(loaded instanceof Map<?, ?> map)) throw new IllegalArgumentException("the file is empty or has no key: value pairs");
        return strings(map);
    }

    private static String reason(RuntimeException e) {
        if (e instanceof org.yaml.snakeyaml.error.MarkedYAMLException marked && marked.getProblemMark() != null)
            return "line " + (marked.getProblemMark().getLine() + 1) + ": " + marked.getProblem();
        return String.valueOf(e.getMessage()).lines().findFirst().orElse("unreadable");
    }

    private static Set<String> union(Set<String> a, Set<String> b) {
        var result = new HashSet<>(a);
        result.addAll(b);
        return Set.copyOf(result);
    }

    private static Set<String> materials() {
        try (var in = MenuLinter.class.getResourceAsStream("/item-materials.txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().collect(Collectors.toUnmodifiableSet());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
