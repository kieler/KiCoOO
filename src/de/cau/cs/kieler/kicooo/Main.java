
package de.cau.cs.kieler.kicooo;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

import de.cau.cs.kieler.kicooo.generators.IGenerator;
import de.cau.cs.kieler.kicooo.generators.JavaGenerator;
import de.cau.cs.kieler.kicooo.generators.TypeScriptGenerator;
import de.cau.cs.kieler.kicooo.model.State;
import mjson.Json;

/**
 * Main class for KiCoOO.
 */
public class Main {

    static final String PACKAGE = "kieler_gen";
    static final String BASE_CLASS_PACKAGE = "base_classes";
    static final String BASE_MODULE = "./base_classes/base";

    /**
     * Main method for KiCoOO.
     *
     * @param args command line arguments
     */
    public static void main(String[] args) {
        System.out.println("KiCoOO - Kieler Compiler for generating Object-Oriented languages");

        Path outputFolder = Paths.get(args[0], PACKAGE);
        String targetLanguage = args.length > 1 ? args[1] : "java";

        if (targetLanguage.startsWith("-")) {
            targetLanguage = "java";
        }

        var arguments = parseArgs(args, 1);

        boolean generateMainClass = arguments.containsKey("--no-main") || arguments.containsKey("-n");

        String outputName = arguments.getOrDefault("-o", arguments.getOrDefault("--output", null));

        // Create output directory if it doesn't exist
        if (!outputFolder.toFile().exists()) {
            outputFolder.toFile().mkdirs();
        }

        // Load the JSON schema for validation
        Json.Schema schema;
        try (var inputStream = Main.class.getResourceAsStream("/sctx_schema.json")) {
            schema = Json.schema(Json.read(new String(inputStream.readAllBytes())));
        } catch (Exception e) {
            System.err.println("Error reading JSON Schema: " + e.getMessage());
            System.exit(-1);
            return;
        }

        Json json;
        try {
            String jsonString = new String(System.in.readAllBytes());
            json = Json.read(jsonString);
            var validation_result = schema.validate(json);
            if (!validation_result.at("ok").asBoolean()) {
                System.err.println("Validation errors:");
                validation_result.at("errors").forEach(System.err::println);
                System.exit(1);
                return;
            }
        } catch (Exception e) {
            System.err.println("Error parsing JSON: " + e.getMessage());
            System.exit(-1);
            return;
        }

        var states = json.asJsonList().stream().map(State::fromJson).toList();
        IGenerator generator = switch (targetLanguage) {
            case "java" -> new JavaGenerator(PACKAGE, BASE_CLASS_PACKAGE);
            case "typescript", "ts" -> new TypeScriptGenerator(BASE_MODULE);
            default -> throw new IllegalArgumentException("Unsupported target language: " + targetLanguage);
        };
        for (var rootState : states) {
            generator.processRootState(rootState, outputFolder, outputName);
        }
        if (generateMainClass) {
            generator.createMainClass(states.get(0), outputFolder);

            // Create State and Region Classes, as well as mjson
            generator.createStaticFiles(outputFolder);
        }
    }

    private static Map<String, String> parseArgs(String[] args, int startIdx) {
        var argMap = new HashMap<String, String>();

        for (int i = startIdx; i < args.length; i++) {
            var currentValue = args[i].strip();
            if (currentValue.startsWith("-")) {
                if (currentValue.contains("=")) {
                    var parts = currentValue.split("=", 1);

                    argMap.put(parts[0].strip(), parts[1].strip());
                } else {
                    argMap.put(currentValue, i + 1 < args.length ? args[i + 1].strip() : null);
                }
            }
        }

        return argMap;
    }

}
