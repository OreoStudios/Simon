package fr.oreostudios.simon.generation;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MenuLinterTest {
    private static List<String> check(String yaml) {
        return new MenuLinter().check(yaml.getBytes(StandardCharsets.UTF_8));
    }

    private static List<String> item(String lines) {
        return check("shop:\n  title: \"&6Shop\"\n  rows: 3\n  items:\n    gem:\n      slot: 13\n      material: DIAMOND\n      " + lines.replace("\n", "\n      "));
    }

    @Test void acceptsAWorkingMenu() {
        assertEquals(List.of(), item("""
                conditions:
                  - type: VAULT_MONEY
                    amount: 5
                view-requirements:
                  - type: PLACEHOLDER
                    placeholder: "%player_level%"
                    operator: ">="
                    value: "10"
                else-item: { material: GRAY_DYE, name: "&7Locked" }
                actions:
                  - type: OPEN_GUI
                    gui: other
                  - type: BACK"""));
    }

    @Test void findsSilentMistakes() {
        for (var entry : Map.ofEntries(
                Map.entry("actions:\n  - \"[console] give {player} stone\"", "type: CONSOLE_COMMAND with command: \"give {player} stone\""),
                Map.entry("actions:\n  - type: PLAYER_MESSAGE\n    text: hi", "action PLAYER_MESSAGE needs message:"),
                Map.entry("conditions:\n  - type: MONEYS\n    amount: 5", "unknown condition type MONEYS"),
                Map.entry("conditions:\n  - type: PERMISSION\n    value: a.b", "reads permission:, not value:"),
                Map.entry("conditions:\n  type: PERMISSION", "nothing is checked"),
                Map.entry("type: INVENTORY", "OPEN_GUI with gui"),
                Map.entry("cooldown: { duration: 1d }", "a normal button ignores it"),
                Map.entry("name: <green>Gem", "Write \"&aGem\""),
                Map.entry("comands: [a]", "does not read comands"),
                Map.entry("else_item: { material: STONE }", "write else-item"),
                Map.entry("commands: [a]\nactions:\n  - type: BACK", "commands are ignored"),
                Map.entry("item_type: itemsadder\nitem_id: \"a:ruby\"", "looks up material, not item_id"),
                Map.entry("actions:\n  - type: SOUND\n    sound: ui.button.click", "UI_BUTTON_CLICK"),
                Map.entry("click_actions:\n  LEFTT: []", "unknown click type LEFTT")).entrySet())
            assertTrue(item(entry.getKey()).toString().contains(entry.getValue()), entry + " -> " + item(entry.getKey()));
    }

    @Test void findsBrokenStructure() {
        assertTrue(check("title: Shop\nrows: 3\nitems:\n  a: {slot: 1, material: STONE}").toString().contains("must be the menu id"));
        assertTrue(check("shop:\n  title: x\n   rows: 3").toString().contains("line 3"));
        assertTrue(check("shop:\n  title: x\n  rows: 1\n  items:\n    a: {slot: 9, material: DIAMOND_SWROD}").toString().contains("the last slot is 8"));
        assertTrue(check("shop:\n  title: x\n  rows: 1\n  items:\n    a: {slot: 1, material: RED_STAINED_GLAS_PANE}").toString().contains("for example use"));
        assertTrue(check("f:\n  type: DIALOG\n  dialog:\n    type: CONFIRMATION\n    buttons:\n      - {label: Yes}").toString().contains("exactly two buttons"));
        assertFalse(check("[]").isEmpty());
        assertFalse(check("").isEmpty());
    }

    @Test void survivesHostileFiles() throws Exception {
        assertFalse(check("a: &a [x,x,x,x,x,x,x,x,x]\nb: &b [*a,*a,*a,*a,*a,*a,*a,*a,*a]\nc: &c [*b,*b,*b,*b,*b,*b,*b,*b,*b]\nd: &d [*c,*c,*c,*c,*c,*c,*c,*c,*c]\ne: [*d,*d,*d,*d,*d,*d,*d,*d,*d,*c,*b,*c,*b,*c,*b,*c,*b,*c,*c,*c,*c,*c]").isEmpty());
        assertFalse(check("shop: !!javax.script.ScriptEngineManager []").isEmpty());
        assertFalse(check("shop:\n  title: x\n  rows: 1\n  items:\n    a: {slot: 0-999999999, material: STONE}").isEmpty());
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("guis/a.yml"));
            zip.write(new byte[25 * 1024 * 1024]);
        }
        assertTrue(new MenuLinter().check(bytes.toByteArray()).toString().contains("20 MiB"));
    }
}
