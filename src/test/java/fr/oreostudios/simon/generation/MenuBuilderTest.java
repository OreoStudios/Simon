package fr.oreostudios.simon.generation;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;
import static org.junit.jupiter.api.Assertions.*;

class MenuBuilderTest {
    private static MenuBuilder.Result build(String json) throws Exception {
        return new MenuBuilder().build(new ObjectMapper().readValue(json.replace('\'', '"'), MenuSpec.class));
    }

    private static MenuBuilder.Result button(String fields) throws Exception {
        return build("{'id':'x','menus':[{'id':'shop','title':'Shop','rows':3,'commands':['/Shop'],'border':'BLACK_STAINED_GLASS_PANE','buttons':[{'id':'b','slot':13,'kind':'button','material':'STONE','name':'B'," + fields + "}]}]}");
    }

    private static Map<?, ?> yaml(MenuBuilder.Result result, String path) {
        return new Yaml().load(new String(result.files().get(path), StandardCharsets.UTF_8));
    }

    @Test void writesWhatSmartMenusReads() throws Exception {
        var result = button("'lore':['<green>Price: 5'],'needs':[{'type':'money','amount':5}],'actions':[{'type':'console_command','value':'/give {player} stone 1'},{'type':'sound','sound':'success'}]");
        assertEquals(List.of(), result.problems());
        var menu = (Map<?, ?>) yaml(result, "guis/x/shop.yml").get("shop");
        var items = (Map<?, ?>) menu.get("items");
        assertEquals("0-9,17-26", ((Map<?, ?>) items.get("border")).get("slots"));
        assertEquals(List.of("shop"), menu.get("commands"));
        assertEquals(Map.of("slot", 13, "material", "STONE", "name", "&fB", "lore", List.of("&aPrice: 5"),
                "conditions", List.of(Map.of("type", "VAULT_MONEY", "amount", 5)),
                "actions", List.of(Map.of("type", "CONSOLE_COMMAND", "command", "give {player} stone 1"), Map.of("type", "SOUND", "sound", "ENTITY_PLAYER_LEVELUP"))), items.get("b"));
        assertArrayEquals(result.zip(), button("'lore':['<green>Price: 5'],'needs':[{'type':'money','amount':5}],'actions':[{'type':'console_command','value':'/give {player} stone 1'},{'type':'sound','sound':'success'}]").zip());
        assertEquals(List.of(), new MenuLinter().check(result.zip()));
    }

    @Test void typedTextNeverReachesTheConsole() throws Exception {
        String ask = "{'id':'x','menus':[{'id':'m','title':'M','rows':1,'commands':['m'],'buttons':[{'id':'b','slot':0,'kind':'ask_in_chat','material':'STONE','name':'B','answer':'%s','actions':[{'type':'%s','value':'eco give %%input%% 5'}]}]}]}";
        assertTrue(build(ask.formatted("text", "console_command")).problems().toString().contains("%input% is typed by players"));
        assertTrue(build(ask.formatted("number", "console_command")).problems().toString().contains("%input% is typed by players"));
        assertTrue(build(ask.formatted("text", "player_command")).valid());
        assertTrue(build(ask.formatted("online_player", "console_command")).valid());

        String form = "{'id':'x','forms':[{'id':'f','title':'F','commands':['f'],'cooldown':'1d','inputs':[{'key':'why','type':'%s','label':'Why','choices':['a','b']}],"
                + "'buttons':[{'label':'Send','actions':[{'type':'random_reward','rewards':[{'chance':100,'commands':['say %%why%%']}]}]}]}]}";
        assertTrue(build(form.formatted("text")).problems().toString().contains("%why% is typed by players"));
        for (String type : List.of("choice", "number", "yes_no")) assertEquals(List.of(), build(form.formatted(type)).problems(), type);
    }

    @Test void explainsWhatWouldGoWrong() throws Exception {
        for (var entry : Map.of(
                "'actions':[{'type':'open_menu','value':'other'}]", "not a menu or form of this set",
                "'needs':[{'type':'item','name':'STONE','amount':1}],'actions':[{'type':'close'}],'rightClick':[{'type':'close'}]", "Make two buttons",
                "'needs':[{'type':'money'}],'actions':[{'type':'close'}]", "needs an amount above 0",
                "'needs':[{'type':'money','amount':-5}],'actions':[{'type':'close'}]", "needs an amount above 0",
                "'actions':[{'type':'random_reward','rewards':[{'chance':60,'message':'hi'},{'chance':60}]}]", "must add up to 100",
                "'actions':[{'type':'message'}]", "message needs a value",
                "'slot':40", "slot must be 0 to 26").entrySet())
            assertTrue(button(entry.getKey()).problems().toString().contains(entry.getValue()), entry + " " + button(entry.getKey()).problems());
        assertFalse(build("{'id':'x'}").valid());
    }

    @Test void aPlayerListFillsTheFreeSlots() throws Exception {
        var result = build("{'id':'x','menus':[{'id':'p','title':'P','rows':6,'commands':['p'],'border':'GRAY_STAINED_GLASS_PANE','buttons':[{'id':'list','kind':'player_list','material':'STONE',"
                + "'name':'%player_name%','actions':[{'type':'player_command','value':'msg %player_name% hi'}]}]}]}");
        assertEquals(List.of(), result.problems());
        var list = (Map<?, ?>) ((Map<?, ?>) ((Map<?, ?>) yaml(result, "guis/x/p.yml").get("p")).get("items")).get("list");
        assertEquals("10-16,19-25,28-34,37-43", list.get("slots"));
        assertEquals("PLAYER_HEAD", list.get("material"));
    }
}
