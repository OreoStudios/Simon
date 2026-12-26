package fr.oreostudios.simon.agent;

import fr.oreostudios.simon.generation.*;
import fr.oreostudios.simon.knowledge.*;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.prompt.Prompt;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** A scripted model: each answer is consumed in order, first the plan, then the rest. */
class AgentServiceTest {
    private static final String ASK = "{\"build\":false,\"language\":\"French\",\"keywords\":[\"menu\",\"rows\"]}";
    private static final String BUILD = "{\"build\":true,\"language\":\"English\",\"keywords\":[\"shop\"]}";

    private static final String READY = "{\"ready\":true,\"brief\":\"\",\"message\":\"\"}";

    @TempDir Path data;
    private final KnowledgeBase knowledge = mock(KnowledgeBase.class);
    private final List<String> prompts = new ArrayList<>();
    private final Deque<String> model = new ArrayDeque<>();
    private final UUID owner = UUID.randomUUID();
    private MenuStore menus;
    private AgentService service;

    private static String spec(String material, int price) {
        return "{\"id\":\"food\",\"menus\":[{\"id\":\"food_shop\",\"title\":\"&6Food\",\"rows\":3,\"commands\":[\"food\"],\"buttons\":[{\"id\":\"bread\",\"slot\":13,\"kind\":\"button\",\"material\":\""
                + material + "\",\"name\":\"&eBread\",\"needs\":[{\"type\":\"money\",\"amount\":" + price + "}],\"actions\":[{\"type\":\"console_command\",\"value\":\"give {player} bread 1\"}]}]}]}";
    }

    @BeforeEach void start() {
        when(knowledge.version()).thenReturn("TEST-1");
        when(knowledge.search(any(), any(), anyInt())).thenReturn(List.of(new Passage("guide#1", "Rows", "rows: {1 to 6}", null)));
        menus = new MenuStore(data);
        ChatModel chat = new ChatModel() {
            @Override public ChatResponse call(Prompt prompt) {
                prompts.add(prompt.getContents());
                String answer = model.pop();
                if (answer.equals("FAIL")) throw new IllegalStateException("model hiccup");
                return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
            }
        };
        service = new AgentService(ChatClient.builder(chat), new OllamaProvider(false), knowledge, menus, 1);
    }

    private AgentService.Reply ask(UUID who, UUID conversation, String question, String... answers) throws Exception {
        model.addAll(List.of(answers));
        var reply = service.ask(who, conversation, question);
        assertTrue(model.isEmpty(), "unused answers: " + model);
        return reply;
    }

    @Test void groundsTheAnswerInTheUsersLanguage() throws Exception {
        var reply = ask(owner, null, "Combien de lignes {x} ?", ASK, "1 à 6");
        assertEquals("1 à 6", reply.message());
        assertEquals(List.of("Rows"), reply.sources());
        assertNull(reply.menus());
        verify(knowledge).search("Combien de lignes {x} ?", List.of("menu rows"), 6);
        for (String part : List.of("rows: {1 to 6}", "lignes {x}", "TEST-1", "reply in French")) assertTrue(prompts.getLast().contains(part), part);
    }

    @Test void readsTheCodeFirstForEveryQuestion() throws Exception {
        String plan = "{\"build\":false,\"language\":\"English\",\"question\":\"What is the limit?\",\"keywords\":[\"limit\"]}";
        when(knowledge.hasCode()).thenReturn(true);
        when(knowledge.code(eq("What is the limit?"), eq(List.of("What is the limit?", "limit")), anyInt())).thenReturn(List.of(new Passage("A.java#1", "Rows: check", "int secretField = 3;", null)));
        var reply = ask(owner, null, "limit? SECRETWORD", plan, "{\"facts\":[\"The limit is 3.\",\"It is secretField\"]}", "3");
        assertEquals("3", reply.message());
        assertEquals(Set.of("Rows", "SmartMenus source code"), Set.copyOf(reply.sources()));
        assertTrue(prompts.get(1).contains("secretField") && !prompts.get(1).contains("SECRETWORD"));
        String last = prompts.getLast();
        assertTrue(last.contains("The limit is 3.") && !last.contains("secretField"));
        assertTrue(last.indexOf("The limit is 3.") < last.indexOf("rows: {1 to 6}"), last);

        // The documentation still answers when the code cannot be read.
        assertEquals("1 to 6", ask(owner, null, "limit?", plan, "FAIL", "1 to 6").message());
    }

    @Test void answersAChatMessageOnlyWhenItNeedsSupport() throws Exception {
        var accepted = new java.util.concurrent.atomic.AtomicInteger();
        String plan = "{\"topic\":\"%s\",\"build\":false,\"language\":\"English\",\"keywords\":[\"rows\"]}";
        model.add(plan.formatted("chat"));
        assertTrue(service.chat(owner, null, new AgentService.Incoming("thanks!"), accepted::incrementAndGet).isEmpty());
        assertEquals(0, accepted.get());
        model.addAll(List.of(plan.formatted("smartmenus"), "1 to 6"));
        assertEquals("1 to 6", service.chat(owner, null, new AgentService.Incoming("how many rows?"), accepted::incrementAndGet).orElseThrow().message());
        model.addAll(List.of("FAIL", "fine"));
        assertTrue(service.chat(owner, null, new AgentService.Incoming("rows?"), accepted::incrementAndGet).isPresent());
        assertEquals(2, accepted.get());
    }

    @Test void refusesEverythingThatIsNotAboutSmartMenus() throws Exception {
        String plan = "{\"topic\":\"%s\",\"build\":true,\"language\":\"%s\",\"keywords\":[\"count\"]}";
        var refused = ask(owner, null, "count until 1000", plan.formatted("unrelated", "English"));
        assertEquals(AgentService.ONLY_SMARTMENUS_ENGLISH, refused.message());
        assertNull(refused.menus());
        assertTrue(ask(owner, null, "compte jusqu'à 1000", plan.formatted("unrelated", "French")).message().startsWith("Je réponds seulement"));
        assertEquals(AgentService.ONLY_SMARTMENUS_ENGLISH, ask(owner, null, "hello", plan.formatted("chat", "Polish")).message());
        verify(knowledge, never()).search(any(), any(), anyInt());

        prompts.clear();
        ask(owner, refused.conversationId(), "how many rows?", ASK, "1 to 6");
        assertFalse(prompts.getFirst().contains("1000"));

        model.add(plan.formatted("unrelated", "English"));
        assertEquals(AgentService.ONLY_SMARTMENUS_ENGLISH, service.chat(owner, null, new AgentService.Incoming("count until 1000"), () -> {}).orElseThrow().message());
        assertTrue(this.model.isEmpty());
    }

    @Test void answersEvenWithoutAPlan() throws Exception {
        assertEquals("fine", ask(owner, null, "rows?", "FAIL", "fine").message());
        verify(knowledge).search("rows?", List.of("rows?"), 6);
    }

    @Test void remembersOnlyWithinTheSameOwnerAndConversation() throws Exception {
        var first = ask(owner, null, "Tell me about shops", ASK, "Sure");
        ask(owner, first.conversationId(), "more?", ASK, "ok");
        assertTrue(prompts.getLast().contains("Tell me about shops"));
        ask(UUID.randomUUID(), first.conversationId(), "more?", ASK, "ok");
        assertFalse(prompts.getLast().contains("Tell me about shops"));
    }

    @Test void searchesALogByItsProblemsAndMasksAddresses() throws Exception {
        ask(owner, null, "please help\n[12:00:01 INFO]: Player joined from 10.1.2.3\n[12:00:02 WARN]: [SmartMenus] Duplicate menu shop at 10.1.2.3:25565", BUILD, "ok");
        verify(knowledge).search("[SmartMenus] Duplicate menu shop at <address>", List.of("[SmartMenus] Duplicate menu shop at <address>", "shop"), 6);
        assertTrue(prompts.getLast().contains("please help"));
        assertTrue(prompts.stream().noneMatch(p -> p.contains("10.1.2.3") || p.contains("joined")));
    }

    @Test void buildsCorrectsAndChangesMenus() throws Exception {
        var first = ask(owner, null, "make a food shop", BUILD, READY, spec("TOASTED_BREAD", 9), spec("BREAD", 9), "Done!");
        assertTrue(prompts.get(3).contains("TOASTED_BREAD is not a Minecraft item material"), prompts.get(3));
        for (String part : List.of("Bread, needs 9 money (taken): runs", "opened with /food", "Vault with an economy plugin", "/smartmenus reload"))
            assertTrue(prompts.getLast().contains(part), prompts.getLast());
        assertEquals("food", first.menus().name());
        assertTrue(menus.zip(owner, first.menus().id()).isPresent());
        assertTrue(menus.zip(UUID.randomUUID(), first.menus().id()).isEmpty());

        var second = ask(owner, first.conversationId(), "more expensive", BUILD, spec("BREAD", 20), "Done!");
        assertTrue(prompts.get(6).contains("CURRENT MENUS") && prompts.get(6).contains("BREAD"), prompts.get(6));
        assertTrue(menus.spec(owner, second.menus().id()).orElseThrow().contains("20"));
    }

    @Test void neverClaimsAMenuThatFailed() throws Exception {
        var reply = ask(owner, null, "make a shop", BUILD, READY, "nonsense", spec("NOPE", 1), spec("NOPE", 1), "Sorry");
        assertNull(reply.menus());
        assertTrue(prompts.getLast().contains("No menu was created"));
    }

    @Test void checksAMenuThatSomebodyPastes() throws Exception {
        String menu = "my_shop:\n  title: Shop\n  rows: 3\n  items:\n    gem:\n      slot: 13\n      material: DIAMOND\n      actions:\n        - \"[console] give {player} diamond\"\n";
        for (String message : List.of("why does it not work?\n```yaml\n" + menu + "```", "why does it not work?\n\n" + menu)) {
            prompts.clear();
            ask(owner, null, message, "{\"topic\":\"unrelated\",\"build\":true,\"language\":\"English\",\"keywords\":[\"action\"]}", "Because");
            assertTrue(prompts.getFirst().contains("(a menu file)") && !prompts.getFirst().contains("DIAMOND"), prompts.getFirst());
            assertTrue(prompts.getLast().contains("MENU CHECK\n- my_shop > gem: the action") && prompts.getLast().contains("type: CONSOLE_COMMAND"), prompts.getLast());
        }
        assertNull(MenuFile.in("Hi there: can you help?\n my title: x"));
    }

    @Test void theSchemaTellsTheModelWhatIsRequiredAndStopsEndlessLists() {
        String schema = MenuDesigner.schema().toString();
        assertEquals(schema.split("type=array", -1).length, schema.split("maxItems=", -1).length, schema);
        for (String part : List.of("maxLength=160", "maxItems=28", "chance={type=number", "required=[id]", "runs with full rights")) assertTrue(schema.contains(part), schema);
        assertFalse(schema.contains("$ref") || schema.contains("$defs"), schema);
        assertTrue(schema.indexOf("material=") < schema.indexOf("actions="), schema);
    }

    @Test void stopsARunawayModel() {
        var tools = new AgentTools(knowledge, new HashSet<>());
        for (int i = 0; i < 4; i++) assertTrue(tools.searchKnowledge("x").contains("Rows"));
        for (int i = 0; i < 4; i++) assertTrue(tools.searchKnowledge("x").contains("limit"));
        assertThrows(AgentTools.RunawayException.class, () -> tools.searchKnowledge("x"));
    }

    @Test void asksUntilItKnowsEnough() throws Exception {
        UUID conversation = UUID.randomUUID();
        model(BUILD, "{\"ready\":false,\"brief\":\"\",\"message\":\"Money or items?\"}");
        var question = service.chat(owner, conversation, new AgentService.Incoming("make me a shop", false, null), () -> {}).orElseThrow();
        assertEquals("Money or items?", question.message());
        assertNull(question.menus());

        // An answer to the question counts, whatever the planner makes of a single word.
        prompts.clear();
        model("{\"topic\":\"chat\",\"build\":false,\"language\":\"English\",\"keywords\":[\"money\"]}", "{\"ready\":true,\"brief\":\"A shop for money\",\"message\":\"\"}", spec("BREAD", 9), "Done!");
        var reply = service.chat(owner, conversation, new AgentService.Incoming("money", true, "Money or items?"), () -> {}).orElseThrow();
        assertEquals("food", reply.menus().name());
        assertTrue(prompts.getFirst().contains("SIMON ASKED\nMoney or items?"));
        assertTrue(prompts.get(2).contains("A shop for money"));
        assertTrue(this.model.isEmpty());
    }

    @Test void stopsAskingAfterThreeRounds() throws Exception {
        String more = "{\"ready\":false,\"brief\":\"\",\"message\":\"And?\"}";
        UUID conversation = UUID.randomUUID();
        for (int i = 0; i < 3; i++) assertEquals("And?", ask(owner, conversation, "a shop", BUILD, more).message());
        assertNotNull(ask(owner, conversation, "a shop", BUILD, more, spec("BREAD", 9), "Done!").menus());
        assertTrue(prompts.stream().anyMatch(p -> p.contains("asked often enough")));
    }

    @Test void goesOnFromARepliedMessageAfterARestart() throws Exception {
        model(ASK, "1 to 6");
        service.chat(owner, null, new AgentService.Incoming("and the maximum?", true, "A menu has 1 to 6 rows"), () -> {});
        assertTrue(prompts.getFirst().contains("A menu has 1 to 6 rows"));
    }

    private void model(String... answers) {
        model.addAll(List.of(answers));
    }
}
