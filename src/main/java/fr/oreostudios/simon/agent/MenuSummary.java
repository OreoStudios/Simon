package fr.oreostudios.simon.agent;

import fr.oreostudios.simon.generation.MenuSpec;
import fr.oreostudios.simon.generation.MenuSpec.*;
import java.util.*;
import java.util.stream.Stream;

/** A specification in one readable line per button. Free buttons say so, because that is what an owner has to notice. */
final class MenuSummary {
    static String of(MenuSpec spec) {
        List<String> lines = new ArrayList<>();
        for (var menu : spec.menus()) {
            lines.add("menu " + menu.id() + " (" + plain(menu.title()) + ", " + menu.rows() + " rows" + opened(menu.commands(), menu.permission()) + ")");
            for (var button : menu.buttons())
                lines.add("  " + plain(button.name()) + (button.kind() == Kind.player_list ? " (one head per online player)" : button.kind() == Kind.ask_in_chat ? " (asks in chat)" : "")
                        + needs(button.needs()) + (button.visibleWith() == null ? "" : ", only visible with permission " + button.visibleWith())
                        + (button.actions().isEmpty() ? button.rightClick().isEmpty() ? ": decoration" : "" : ": " + actions(button.actions()))
                        + (button.rightClick().isEmpty() ? "" : "; right click: " + actions(button.rightClick())));
        }
        for (var form : spec.forms()) {
            lines.add("form " + form.id() + " (" + plain(form.title()) + opened(form.commands(), form.permission())
                    + (form.cooldown() == null ? "" : ", can be opened once every " + form.cooldown()) + ")");
            for (var input : form.inputs()) lines.add("  field " + plain(input.label()) + " (" + input.type() + ")");
            for (var button : form.buttons()) lines.add("  " + plain(button.label()) + needs(button.needs()) + (button.actions().isEmpty() ? ": closes the form" : ": " + actions(button.actions())));
        }
        return "\n- " + String.join("\n- ", lines);
    }

    /** The plugins the menus cannot work without. */
    static String requirements(MenuSpec spec) {
        var plugins = new TreeSet<String>();
        Stream.concat(spec.menus().stream().flatMap(m -> m.buttons().stream()).flatMap(b -> b.needs().stream()),
                spec.forms().stream().flatMap(f -> f.buttons().stream()).flatMap(b -> b.needs().stream())).forEach(need -> {
            switch (need.type() == null ? Need.permission : need.type()) {
                case money -> plugins.add("Vault with an economy plugin");
                case currency -> plugins.add("OEssentials");
                case region -> plugins.add("WorldGuard");
                case rank -> plugins.add("LuckPerms");
                case placeholder -> plugins.add("PlaceholderAPI");
                default -> { }
            }
        });
        return plugins.isEmpty() ? "" : "\nNeeds these plugins on the server: " + String.join(", ", plugins);
    }

    static String command(MenuSpec spec) {
        return Stream.concat(spec.menus().stream().map(Menu::commands), spec.forms().stream().map(Form::commands)).flatMap(List::stream).findFirst().map(c -> "/" + c)
                .orElse("/smartmenus open <menu id>");
    }

    private static String opened(List<String> commands, String permission) {
        return (commands.isEmpty() ? "" : ", opened with /" + String.join(" or /", commands)) + (permission == null ? "" : ", needs permission " + permission);
    }

    private static String needs(List<Requirement> needs) {
        return needs.isEmpty() ? "" : ", needs " + String.join(" and ", needs.stream().map(n -> switch (n.type()) {
            case money -> number(n.amount()) + " money (taken)";
            case item -> number(n.amount()) + " " + n.name() + " (taken)";
            case xp_levels -> number(n.amount()) + " XP levels (taken)";
            case xp_points -> number(n.amount()) + " XP points (taken)";
            case currency -> number(n.amount()) + " " + n.name() + " (taken)";
            case placeholder -> n.name() + " " + (n.operator() == null ? "==" : n.operator()) + " " + n.value();
            default -> n.type() + " " + n.name();
        }).toList());
    }

    private static String actions(List<Action> actions) {
        return String.join(", ", actions.stream().filter(a -> a.type() != Do.sound).map(a -> switch (a.type() == null ? Do.message : a.type()) {
            case console_command -> "runs \"" + a.value() + "\" from the console";
            case player_command -> "runs \"/" + a.value() + "\" as the player";
            case open_menu -> "opens " + a.value();
            case back -> "goes back";
            case close -> "closes";
            case teleport -> "teleports to " + a.value() + " " + number(a.x()) + " " + number(a.y()) + " " + number(a.z());
            case server -> "connects to " + a.value();
            case random_reward -> "gives one of " + String.join(" / ", a.rewards().stream().map(r -> number(r.chance()) + "% " + String.join(" + ", r.commands())).toList());
            default -> "shows a " + a.type();
        }).distinct().toList());
    }

    private static String plain(String text) {
        return text == null ? "" : text.replaceAll("&#[0-9a-fA-F]{6}|&[0-9a-fk-orA-FK-OR]|<[^>]*>", "").strip();
    }

    private static String number(Double value) {
        return value == null ? "?" : value == Math.rint(value) ? String.valueOf(value.longValue()) : String.valueOf(value);
    }

    private MenuSummary() {}
}
