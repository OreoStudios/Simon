package fr.oreostudios.simon.agent;

import fr.oreostudios.simon.diagnostics.LogReader;
import fr.oreostudios.simon.generation.*;
import fr.oreostudios.simon.knowledge.KnowledgeBase;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import org.slf4j.*;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.*;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.model.ModelOptionsUtils;
import org.springframework.ai.tool.execution.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.stereotype.Service;

/** One question: plan it, then either build menus or answer from the knowledge base. */
@Service
@Profile("ai")
class AgentService {
    private static final Logger LOG = LoggerFactory.getLogger(AgentService.class);
    private static final int MAX_HISTORY = 6, MAX_REMEMBERED = 4000, WAIT_SECONDS = 60, MAX_ANSWER = 1500, MAX_QUESTION = 12_000;

    private static final String MISSING = "NOT_IN_DOCS";

    record Reply(String message, UUID conversationId, List<String> sources, MenuStore.Stored menus) {}
    /** @param direct  an explicit reply to one of Simon's messages
     *  @param earlier that message, for when the conversation is no longer remembered */
    record Incoming(String text, boolean direct, String earlier) {
        Incoming(String text) {
            this(text, false, null);
        }
    }
    record Plan(String language, String topic, boolean build, String question, List<String> keywords) {
        Plan about(boolean build) {
            return new Plan(language, "smartmenus", build, question, keywords);
        }
    }

    /** Closed lists and short words: an open-ended schema lets small models ramble until the answer is cut off. */
    private static final String PLAN_SCHEMA = """
            {"type": "object", "required": ["language", "topic", "build", "question", "keywords"], "properties": {
              "language": {"type": "string", "enum": ["English", "French", "Spanish", "Portuguese", "German", "Italian", "Dutch",
                "Polish", "Russian", "Turkish", "Arabic", "Chinese", "Japanese", "Korean", "Other"]},
              "topic": {"type": "string", "enum": ["smartmenus", "unrelated", "chat"]},
              "build": {"type": "boolean"},
              "question": {"type": "string", "maxLength": 200},
              "keywords": {"type": "array", "minItems": 2, "maxItems": 8, "items": {"type": "string", "maxLength": 30}}}}
            """;

    /** Fixed sentences: a refusal costs no second model call, and no clever message can talk it round. */
    private static final Map<String, String> ONLY_SMARTMENUS = Map.of(
            "French", "Je réponds seulement aux questions sur SmartMenus : menus, boutiques, boutons, formulaires et erreurs du serveur.",
            "Spanish", "Solo respondo preguntas sobre SmartMenus: menús, tiendas, botones, formularios y errores del servidor.",
            "German", "Ich beantworte nur Fragen zu SmartMenus: Menüs, Shops, Buttons, Formulare und Serverfehler.");
    static final String ONLY_SMARTMENUS_ENGLISH = "I only help with SmartMenus: menus, shops, buttons, forms and server errors.";

    static final class BusyException extends RuntimeException {}

    private final ChatClient client;
    private final ChatClient planner;
    private final ModelProvider models;
    private final MenuDesigner designer;
    private final Interviewer interviewer;
    private final CodeReader codeReader;
    private final BeanOutputConverter<Plan> plans = new BeanOutputConverter<>(Plan.class);
    private final KnowledgeBase knowledge;
    private final MenuStore menus;
    private final Semaphore slots;
    private final ConversationMemory memory = new ConversationMemory();

    AgentService(ChatClient.Builder builder, ModelProvider models, KnowledgeBase knowledge, MenuStore menus, @Value("${simon.agent.parallel}") int parallel) {
        this.models = models;
        this.client = builder.clone().defaultSystem(Prompts.SYSTEM.formatted(knowledge.version())).defaultOptions(models.text(MAX_ANSWER)).build();
        this.planner = builder.clone().defaultSystem(Prompts.PLANNER).defaultOptions(
                models.json("plan", ModelOptionsUtils.jsonToMap(PLAN_SCHEMA), 300)).build();
        this.interviewer = new Interviewer(builder, models);
        this.designer = new MenuDesigner(builder, models);
        this.codeReader = new CodeReader(builder, models, knowledge);
        this.knowledge = knowledge;
        this.menus = menus;
        this.slots = new Semaphore(parallel, true);
    }

    Reply ask(UUID owner, UUID conversation, String question) throws IOException, InterruptedException {
        return chat(owner, conversation, new Incoming(question), null).orElseThrow();
    }

    /** Empty when the message is small talk. accepted runs before the slow part; null answers every message. */
    Optional<Reply> chat(UUID owner, UUID conversation, Incoming incoming, Runnable accepted) throws IOException, InterruptedException {
        var session = new ConversationMemory.Session(owner, conversation == null ? UUID.randomUUID() : conversation);
        if (!slots.tryAcquire(WAIT_SECONDS, TimeUnit.SECONDS)) throw new BusyException();
        try {
            String question = incoming.text();
            var history = memory.history(session);
            if (history.isEmpty() && incoming.earlier() != null && !incoming.earlier().isBlank())
                history = List.of(new ConversationMemory.Turn("(earlier message)", cut(incoming.earlier()), null));
            var last = history.isEmpty() ? null : history.getLast();
            UUID current = last == null ? null : last.menus();
            int asked = last == null ? 0 : last.asked();
            boolean log = LogReader.isLog(question);
            String file = log ? null : MenuFile.in(question);
            // A long file would hide what the user wants from the planner.
            Plan plan = plan(log ? describe(question) : file == null ? question : question.replace(file, "\n(a menu file)\n"), history);
            boolean waited = incoming.direct() && asked > 0 && !"unrelated".equals(plan.topic());
            if (waited) plan = plan.about(true);
            else if (file != null && plan.topic() != null && !"smartmenus".equals(plan.topic())) plan = plan.about(false);
            if (accepted != null) {
                if (!log && "chat".equals(plan.topic())) return Optional.empty();
                accepted.run();
            }
            // Not remembered: a refused message must not become the context of the next one.
            if (!log && ("unrelated".equals(plan.topic()) || "chat".equals(plan.topic()))) {
                String refusal = plan.language() == null ? ONLY_SMARTMENUS_ENGLISH : ONLY_SMARTMENUS.getOrDefault(plan.language(), ONLY_SMARTMENUS_ENGLISH);
                return Optional.of(new Reply(refusal, session.conversation(), List.of(), null));
            }
            Set<String> sources = new LinkedHashSet<>();
            MenuStore.Stored created = null;
            String answer;
            if (plan.build() && !log) {
                String currentSpec = current == null ? null : menus.spec(owner, current).orElse(null);
                var interview = currentSpec == null ? interviewer.next(messages(history), question, asked, plan.language())
                        : new Interviewer.Result(true, "", "");
                if (interview.ready()) {
                    String request = question + (interview.brief().isBlank() ? "" : "\n\nAGREED WITH THE USER\n" + interview.brief());
                    var design = designer.design(messages(history), request + namesIn(plan), currentSpec);
                    if (design.spec() != null) created = menus.save(owner, design.spec(), design.result().zip());
                    answer = present(question, plan, design);
                    asked = 0;
                } else {
                    answer = interview.message().strip();
                    asked++;
                }
            } else {
                answer = answer(question, file, log, plan, history, sources);
            }
            memory.append(session, new ConversationMemory.Turn(cut(question), cut(answer), created == null ? current : created.id(), asked));
            return Optional.of(new Reply(answer, session.conversation(), List.copyOf(sources), created));
        } finally {
            slots.release();
        }
    }

    /** Without a plan the question is still answered, only with a weaker search. */
    private Plan plan(String question, List<ConversationMemory.Turn> history) {
        String context = "";
        if (!history.isEmpty()) {
            var last = history.getLast();
            context = "PREVIOUS MESSAGE\n" + cut(last.question()) + "\n\n" + (last.asked() > 0 || last.question().equals("(earlier message)")
                    ? "SIMON ASKED\n" + last.answer() + "\n\n" : "");
        }
        try {
            Plan plan = plans.convert(planner.prompt().messages(new UserMessage(context + "MESSAGE\n" + question)).call().content());
            if (plan != null) return new Plan("Other".equals(plan.language()) ? null : plan.language(), plan.topic(), plan.build(), plan.question(),
                    Objects.requireNonNullElse(plan.keywords(), List.of()));
        } catch (RuntimeException e) {
            LOG.warn("No plan for this question: {}", e.getMessage());
        }
        return new Plan(null, null, false, null, List.of());
    }

    private String answer(String question, String file, boolean log, Plan plan, List<ConversationMemory.Turn> history, Set<String> sources) {
        String words = log ? String.join("\n", LogReader.problems(question)) : file == null ? question : question.replace(file, " ");
        List<String> queries = new ArrayList<>();
        // The documentation is in English: the words of a French question would only match by accident.
        if (log || plan.keywords().isEmpty() || "English".equals(plan.language())) queries.add(words);
        if (!plan.keywords().isEmpty()) queries.add(String.join(" ", plan.keywords()));
        String found = "KNOWLEDGE\n" + AgentTools.format(knowledge.search(words, queries, models.passages()), sources);
        String asked = "USER MESSAGE\n" + (log ? describe(question) : question.length() <= MAX_QUESTION ? question : question.substring(0, MAX_QUESTION) + "\n(shortened)") + (file == null ? "" : MenuFile.report(file));
        boolean readable = knowledge.hasCode() && plan.question() != null && !plan.question().isBlank();
        if (readable) {
            String answer = say(history, found + asked + replyIn(plan) + "\n(If the KNOWLEDGE does not contain the exact answer, reply only "
                    + MISSING + ".)", sources);
            if (!answer.contains(MISSING)) return answer;
            // The documentation is quicker and easier to read right, so the code only fills its gaps.
            var facts = codeReader.facts(plan.question(), plan.keywords());
            if (!facts.isEmpty()) {
                sources.add("SmartMenus source code");
                found += "[Read from the source code]\n- " + String.join("\n- ", facts) + "\n\n";
            }
        }
        return say(history, found + asked + replyIn(plan), sources);
    }

    private String say(List<ConversationMemory.Turn> history, String prompt, Set<String> sources) {
        var messages = messages(history);
        messages.add(new UserMessage(prompt));
        var request = client.prompt().messages(messages);
        if (models.tools()) request = request.tools(new AgentTools(knowledge, sources));
        return orElse(request.call().content(),
                "I could not find an answer. Please try to describe the problem in other words.");
    }

    /** The facts come from the build, the model only words them in the user's language. */
    private String present(String question, Plan plan, MenuDesigner.Design design) {
        String facts;
        if (design.spec() == null) {
            facts = "No menu was created. Remaining problems:\n- " + String.join("\n- ", design.problems())
                    + "\nApologise in two short sentences without technical words, and say in plain language what they could change or tell you.";
        } else {
            facts = "Everything in the user message is done: these are the finished menus " + design.spec().id() + ", with any requested change already applied."
                    + " They passed the format check and were not tested on a server.\nContents: "
                    + MenuSummary.of(design.spec()) + "\nThe application shows a download button, do not write a link."
                    + MenuSummary.requirements(design.spec())
                    + "\nInstall: 1. unzip into plugins/SmartMenus/ so that the files land in its guis folder 2. run /smartmenus reload 3. open it with "
                    + MenuSummary.command(design.spec())
                    + "\nEnd with one short sentence: they can reply here to change anything."
                    + "\nTell the user what is in it and how to install it, in at most 14 lines and in plain words, one line per button or group of buttons. Add nothing that is not listed here.";
        }
        return orElse(client.prompt().messages(new UserMessage("BUILD RESULT\n" + facts + "\n\nUSER MESSAGE\n" + question + replyIn(plan))).call().content(),
                design.spec() == null ? "I could not build this menu." : "Your menus " + design.spec().id() + " are ready.");
    }

    private static String namesIn(Plan plan) {
        return plan.language() == null ? "" : "\n\n(Write names in " + plan.language() + ".)";
    }

    private static String replyIn(Plan plan) {
        return "\n\n(Write your reply in " + (plan.language() == null ? "the language of the user message" : plan.language()) + ".)";
    }

    /** What the user wrote around a pasted log, then the lines that matter. */
    private static String describe(String log) {
        String words = String.join(" ", log.lines().filter(l -> !l.isBlank() && !l.matches("\\s*(\\[|at |\\.\\.\\. |Caused by|[\\w.$]+(Exception|Error)).*")).limit(5).toList());
        var problems = LogReader.problems(log);
        return cut(words) + "\nServer log, relevant lines:\n" + (problems.isEmpty() ? "(no warnings or errors)" : String.join("\n", problems));
    }

    private static List<Message> messages(List<ConversationMemory.Turn> history) {
        List<Message> messages = new ArrayList<>();
        for (var turn : history.subList(Math.max(0, history.size() - MAX_HISTORY), history.size())) {
            messages.add(new UserMessage(turn.question()));
            messages.add(new AssistantMessage(turn.answer()));
        }
        return messages;
    }

    private static String orElse(String answer, String fallback) {
        return answer == null || answer.isBlank() ? fallback : answer.strip();
    }

    private static String cut(String text) {
        return text.length() <= MAX_REMEMBERED ? text : text.substring(0, MAX_REMEMBERED);
    }

    @Configuration
    @Profile("ai")
    static class Tools {
        /** Bad arguments go back to the model to correct. A runaway loop ends the request. */
        @Bean ToolExecutionExceptionProcessor toolErrors() {
            return DefaultToolExecutionExceptionProcessor.builder().rethrowExceptions(List.of(AgentTools.RunawayException.class)).build();
        }
    }
}
