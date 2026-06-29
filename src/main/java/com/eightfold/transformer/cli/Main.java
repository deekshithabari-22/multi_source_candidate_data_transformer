package com.eightfold.transformer.cli;

import com.eightfold.transformer.pipeline.Pipeline;
import com.eightfold.transformer.project.OutputConfig;
import com.eightfold.transformer.server.WebServer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Thin CLI surface for the transformer.
 *
 * <pre>
 *   transform --inputs &lt;files-or-dir...&gt; [--config config.json]
 *             [--out out.json] [--region US] [--quiet]
 *   serve     [--port 8080]
 * </pre>
 */
public final class Main {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    public static void main(String[] args) throws Exception {
        if (args.length == 0) { printUsage(); return; }
        String command = args[0];
        Args a = Args.parse(args);

        switch (command) {
            case "transform" -> runTransform(a);
            case "serve" -> new WebServer(a.intOpt("--port", 8080)).start();
            case "-h", "--help", "help" -> printUsage();
            default -> {
                // Allow `transform` to be implicit when first arg is a flag.
                if (command.startsWith("--")) runTransform(Args.parse(prepend("transform", args)));
                else { System.err.println("Unknown command: " + command); printUsage(); System.exit(2); }
            }
        }
    }

    private static void runTransform(Args a) throws Exception {
        List<String> inputPaths = a.listOpt("--inputs");
        if (inputPaths.isEmpty()) {
            System.err.println("error: --inputs is required (files or a directory)");
            System.exit(2);
        }
        String region = a.opt("--region", "US");
        boolean quiet = a.flag("--quiet");

        // Gather input files (expand directories).
        List<Pipeline.Input> inputs = new ArrayList<>();
        for (String path : inputPaths) {
            Path p = Paths.get(path);
            if (Files.isDirectory(p)) {
                try (Stream<Path> s = Files.list(p)) {
                    for (Path f : s.filter(Files::isRegularFile).sorted().toList()) {
                        inputs.add(readInput(f));
                    }
                }
            } else if (Files.isRegularFile(p)) {
                inputs.add(readInput(p));
            } else {
                System.err.println("warning: input not found, skipping: " + path);
            }
        }

        Pipeline pipeline = new Pipeline(region);
        Pipeline.Result result = pipeline.run(inputs);

        // Project to requested shape.
        List<ObjectNode> out;
        String configPath = a.opt("--config", null);
        if (configPath != null) {
            OutputConfig config = MAPPER.readValue(Files.readAllBytes(Paths.get(configPath)), OutputConfig.class);
            out = pipeline.project(result.profiles(), config);
        } else {
            out = pipeline.projectDefault(result.profiles());
        }

        String json = MAPPER.writeValueAsString(out);
        String outPath = a.opt("--out", null);
        if (outPath != null) {
            Files.writeString(Paths.get(outPath), json);
            if (!quiet) System.err.println("wrote " + out.size() + " profile(s) to " + outPath);
        } else {
            System.out.println(json);
        }

        if (!quiet && !result.warnings().isEmpty()) {
            System.err.println("\n-- warnings (" + result.warnings().size() + ") --");
            for (Pipeline.Warning w : result.warnings()) {
                System.err.println("  [" + w.source() + "] " + w.message());
            }
        }
    }

    private static Pipeline.Input readInput(Path p) throws IOException {
        return new Pipeline.Input(p.getFileName().toString(), Files.readAllBytes(p));
    }

    private static String[] prepend(String first, String[] rest) {
        String[] out = new String[rest.length + 1];
        out[0] = first;
        System.arraycopy(rest, 0, out, 1, rest.length);
        return out;
    }

    private static void printUsage() {
        System.out.println("""
            Multi-Source Candidate Data Transformer

            Usage:
              transform --inputs <files-or-dir...> [--config <config.json>]
                        [--out <out.json>] [--region <ISO2>] [--quiet]
              serve     [--port <port>]

            Examples:
              transform --inputs samples/inputs --out out.json
              transform --inputs samples/inputs --config samples/configs/custom_minimal.json
              serve --port 8080
            """);
    }
}

