package fr.oreostudios.simon.agent;

import fr.oreostudios.simon.generation.*;
import java.lang.reflect.*;
import java.util.*;
import org.slf4j.*;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.*;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.model.ModelOptionsUtils;
import org.springframework.ai.util.json.schema.JsonSchemaGenerator;

/**
 * Asks the model for a {@link MenuSpec} under a JSON schema that is enforced while generating.
 * Free tool calls with nested arguments fail too often on models that fit a normal server.
 */
final class MenuDesigner {
    private static final Logger LOG = LoggerFactory.getLogger(MenuDesigner.class);
    private static final int ATTEMPTS = 3, MAX_TOKENS = 6000, MAX_BUTTONS = 28, MAX_LIST = 10, MAX_TEXT = 160;

    /** @param spec null when no attempt produced valid menus */
    record Design(MenuSpec spec, MenuBuilder.Result result, List<String> problems) {}

    private final ChatClient client;
    private final BeanOutputConverter<MenuSpec> converter = new BeanOutputConverter<>(MenuSpec.class);
    private final MenuBuilder builder = new MenuBuilder();

    MenuDesigner(ChatClient.Builder builder, ModelProvider models) {
        this.client = builder.clone().defaultSystem(Prompts.DESIGNER + ModelOptionsUtils.toJsonString(schema()))
                .defaultOptions(models.json("menus", schema(), MAX_TOKENS)).build();
    }

    /**
     * The schema of {@link MenuSpec} with two changes. Types used in several places are written out, because limits have to reach
     * them and not every provider follows references. Lists and texts get an upper limit, because a small model can
     * append to one list until the request times out. Fields keep the order of the record, because the model writes
     * them in schema order: what a button is before what it does.
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> schema() {
        var schema = ModelOptionsUtils.jsonToMap(JsonSchemaGenerator.generateForType(MenuSpec.class));
        var shared = (Map<String, Object>) schema.remove("$defs");
        return prepare(schema, MenuSpec.class, MAX_LIST, shared == null ? Map.of() : shared);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> prepare(Map<String, Object> schema, Type type, int max, Map<String, Object> shared) {
        if (schema.get("$ref") instanceof String reference) {
            var target = new LinkedHashMap<>((Map<String, Object>) shared.get(reference.substring(reference.lastIndexOf('/') + 1)));
            schema.forEach((key, value) -> {
                if (!key.equals("$ref")) target.put(key, value);
            });
            schema = target;
        }
        var result = new LinkedHashMap<>(schema);
        if ("array".equals(schema.get("type"))) {
            result.put("maxItems", max);
            result.put("items", prepare((Map<String, Object>) schema.get("items"), ((ParameterizedType) type).getActualTypeArguments()[0], MAX_LIST, shared));
        } else if ("object".equals(schema.get("type"))) {
            var properties = new LinkedHashMap<String, Object>();
            for (var field : ((Class<?>) type).getRecordComponents())
                properties.put(field.getName(), prepare(((Map<String, Map<String, Object>>) schema.get("properties")).get(field.getName()), field.getGenericType(),
                        field.getName().equals("buttons") ? MAX_BUTTONS : MAX_LIST, shared));
            result.put("properties", properties);
        } else if ("string".equals(schema.get("type")) && !schema.containsKey("enum")) result.put("maxLength", MAX_TEXT);
        return result;
    }

    Design design(List<Message> history, String request, String currentSpec) {
        List<Message> messages = new ArrayList<>(history);
        messages.add(new UserMessage((currentSpec == null ? "" : "CURRENT MENUS\n" + currentSpec + "\n\n") + "REQUEST\n" + request));
        List<String> problems = List.of();
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            String answer = client.prompt().messages(messages).call().content();
            try {
                MenuSpec spec = converter.convert(answer == null ? "" : answer);
                var result = builder.build(spec);
                if (result.valid()) return new Design(spec, result, List.of());
                problems = result.problems();
            } catch (RuntimeException e) {
                problems = List.of("the specification was not complete JSON");
            }
            LOG.info("Menu attempt {} rejected: {}", attempt + 1, problems);
            messages.add(new AssistantMessage(answer == null ? "" : answer));
            messages.add(new UserMessage("Correct these problems and return the complete specification again:\n- " + String.join("\n- ", problems)));
        }
        return new Design(null, null, problems);
    }
}
