package fr.oreostudios.simon.agent;

import fr.oreostudios.simon.generation.MenuLinter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

/** A menu somebody pasted or attached: found in the message and checked by code, so the model only has to explain the result. */
final class MenuFile {
    private static final int MAX_PROBLEMS = 12;
    private static final Pattern FENCED = Pattern.compile("(?s)```(?:ya?ml)?[ \\t]*\\n(.*?)```");
    /** From the first unindented key with something indented below it, or the comments before it, to the end. */
    private static final Pattern PASTED = Pattern.compile("(?ms)^(?:#[^\\n]*\\n|[ \\t]*\\n)*[A-Za-z0-9_\"'-]+:[ \\t]*(?:#[^\\n]*)?\\n(?:[ \\t]*\\n|[ \\t]*#[^\\n]*\\n)*[ \\t]+\\S.*\\z");
    private static final Pattern MENU = Pattern.compile("(?m)^\\s+(?:title|rows|items|dialog|commands|material):");

    /** @return the YAML as it stands in the message, or null */
    static String in(String message) {
        for (Pattern pattern : List.of(FENCED, PASTED)) {
            var match = pattern.matcher(message);
            while (match.find()) {
                String yaml = pattern == FENCED ? match.group(1) : match.group();
                if (MENU.matcher(yaml).results().limit(2).count() == 2) return yaml;
            }
        }
        return null;
    }

    static String report(String yaml) {
        var problems = new MenuLinter().check(yaml.getBytes(StandardCharsets.UTF_8));
        return "\n\nMENU CHECK\n" + (problems.isEmpty() ? "No problem found in the format." : "- " + String.join("\n- ", problems.stream().limit(MAX_PROBLEMS).toList())
                + (problems.size() > MAX_PROBLEMS ? "\n(and " + (problems.size() - MAX_PROBLEMS) + " more)" : ""));
    }

    private MenuFile() {}
}
