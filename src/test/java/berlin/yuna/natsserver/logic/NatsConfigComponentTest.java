package berlin.yuna.natsserver.logic;

import berlin.yuna.clu.logic.Terminal;
import berlin.yuna.natsserver.UpstreamApi;
import berlin.yuna.natsserver.config.NatsStreamingConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URL;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static berlin.yuna.natsserver.config.NatsStreamingConfig.NATS_BINARY_PATH;
import static berlin.yuna.natsserver.config.NatsStreamingConfig.NATS_STREAMING_VERSION;
import static berlin.yuna.natsserver.config.NatsStreamingOptions.natsStreamingBuilder;
import static java.lang.String.format;
import static java.util.Arrays.stream;
import static java.util.Objects.requireNonNull;
import static java.util.Optional.ofNullable;
import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toList;
import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;

@Tag("IntegrationTest")
@DisplayName("NatsServer ConfigTest")
@SuppressWarnings("resource")
class NatsConfigComponentTest {

    public static final Pattern RELEASE_PATTERN = Pattern.compile("\"tag_name\":\"(?<version>.*?)\"");

    @Test
    @DisplayName("Compare nats with java config")
    void compareNatsConfig() throws Exception {
        final String newNatsVersion = updateNatsVersion();
        final NatsStreaming nats = new NatsStreaming(natsStreamingBuilder().autostart(false).port(-1).config(NATS_STREAMING_VERSION, newNatsVersion));
        // The default path is shared across versions. A configured test binary belongs to its version.
        if (nats.getValue(NATS_BINARY_PATH) == null) {
            Files.deleteIfExists(nats.binary());
        }
        nats.downloadNats();
        final Path natsServerPath = nats.binary();


        final var console = new ArrayList<String>();
        new Terminal().consumerInfoStream(console::add).consumerErrorStream(console::add).timeoutMs(10000).execute(natsServerPath.toString() + " --help");
        final var helpMenuFull = console.stream().map(String::trim).filter(s -> !s.isBlank() && !s.isEmpty()).collect(toList());
        final List<String[]> helpMenuItems = getHelpMenuItems(console);
        final var missingKeyOrDesc = helpMenuItems.stream().map(NatsConfigComponentTest::explainNatsConfig).filter(Objects::nonNull).collect(toList());
        final var removedConfigs = stream(NatsStreamingConfig.values()).filter(config -> config.key() != null).filter(config -> helpMenuItems.stream().noneMatch(item -> config.key().equals(item[0]))).collect(toList());
        assertThat(
                "Missing key or description of nats \n [" + nats.binary() + "] \n"
                        + "missingConfigs [" + missingKeyOrDesc.size() + "/" + helpMenuItems.size() + "] [\n\n" + String.join("\n", missingKeyOrDesc) + "\n\n]\n"
                        + "helpMenuList [\n\n" + String.join("\n", helpMenuFull) + "\n\n]\n",
                missingKeyOrDesc.size(),
                is(0)
        );
        assertThat("Config was removed by nats \n [" + nats.binary() + "] \n", removedConfigs, is(empty()));
    }

    @Test
    @DisplayName("Compare config key with one dash")
    void getKey_WithOneDash_ShouldBeSuccessful() {
        assertThat(NatsStreamingConfig.ADDR.key(), is(equalTo("--addr")));
    }

    @Test
    @DisplayName("Compare config key with equal sign")
    void getKey_WithBoolean_ShouldAddOneEqualSign() {
        assertThat(NatsStreamingConfig.CLUSTER_ID.key(), is(equalTo("--cluster_id")));
    }

    private String updateNatsVersion() throws IOException {
        try (final Stream<Path> stream = Files.walk(FileSystems.getDefault().getPath(System.getProperty("user.dir")), 99)) {
            final Path configJavaFile = stream.filter(path -> path.getFileName().toString().equalsIgnoreCase(NatsStreamingConfig.class.getSimpleName() + ".java")).findFirst().orElse(null);
            return updateNatsVersion(configJavaFile, UpstreamApi.get("/releases/latest"));
        }
    }

    private static String updateNatsVersion(final Path configJavaFile, final String release_json) throws IOException {
        final Matcher matcher = RELEASE_PATTERN.matcher(release_json);
        if (matcher.find()) {
            final String version = matcher.group("version");
            System.out.println("LATEST NATS VERSION [" + version + "]");
            final String content = Files.readString(requireNonNull(configJavaFile));
            final String prefix = NATS_STREAMING_VERSION.name() + "(null, \"";
            final String declaration = prefix + NATS_STREAMING_VERSION.defaultValueStr() + "\"";
            if (!content.contains(declaration)) throw new IOException("Missing NATS_STREAMING_VERSION declaration in " + configJavaFile);
            Files.writeString(configJavaFile, content.replace(declaration, prefix + version + "\""));
            return version;
        } else {
            throw new IllegalStateException("Could not update nats server version");
        }
    }

    private static List<String[]> getHelpMenuItems(final Collection<String> lines) {
        return lines
                .stream()
                .map(String::trim)
                .filter(line -> line.startsWith("-"))
                .filter(line -> line.indexOf(" ", indexOfFirstKey(line)) != -1)
                .map(line -> {
                            final String[] result = new String[3];
                            final int fromIndex = indexOfFirstKey(line);
                            final var typeIndex = Stream.of(line.indexOf(" ", fromIndex), line.indexOf("=", fromIndex), line.indexOf("<", fromIndex)).filter(i -> i != -1).min(Integer::compareTo).orElse(fromIndex);
                            result[0] = parseKey(line, fromIndex, typeIndex).replace(",", "").trim();
                            result[1] = parseType(line, typeIndex).trim();
                            result[2] = line.substring(result[1].isEmpty() ? typeIndex : line.indexOf(">", fromIndex) + 1).replace("[=<pid>]", "").trim();
                            return result;
                        }

                )
                .filter(kv -> !"--version".equals(kv[0]))
                .collect(Collectors.toList());
    }

    private static String parseKey(final String line, final int index, final Integer typeIndex) {
        final var keys = line.substring(index, typeIndex).split(" ");
        return keys[keys.length - 1];
    }

    private static String parseType(final String line, final int index) {
        var result = line.substring(index).trim();
        if (!Character.isLetterOrDigit(result.charAt(0))) {
            result = result.startsWith("=") ? result.substring(1) : result;
            result = result.startsWith("<") && result.contains(">") ? result.substring(1, result.indexOf(">")) : result;
            result = result.startsWith("[") && result.contains("]") ? result.substring(1, result.indexOf("]")) : result;
            return result;
        }
        return "";
    }

    private static Class<?> parseType(final String type) {
        switch (type) {
            case "host":
            case "addr":
            case "user":
            case "rurl":
            case "token":
            case "string":
            case "signal":
            case "duration":
            case "password":
            case "server_name":
                return String.class;
            case "bool":
                return Boolean.class;
            case "dir":
            case "file":
                return Path.class;
            case "url":
            case "rurl-1":
            case "cluster-url":
                return URL.class;
            case "int":
            case "len":
            case "size":
            case "port":
            case "limit":
            case "number":
                return Integer.class;
            case "":
                return null;
            default:
                throw new IllegalArgumentException("Unknown type [" + type + "]");
        }
    }

    private static Integer indexOfFirstKey(final String line) {
        return Optional.of(line.lastIndexOf("--")).filter(i -> i != -1)
                .or(() -> Optional.of(line.indexOf("-")).filter(i -> i != -1))
                .orElse(0);
    }

    private static String explainNatsConfig(final String[] kv) {
        final var hasKey = stream(NatsStreamingConfig.values()).anyMatch(config -> kv[0].equals(config.key()));
        final var hasDec = stream(NatsStreamingConfig.values()).anyMatch(config -> kv[2].equals(config.description().split("\n")[0].trim()));
        final var typeMissmatch = stream(NatsStreamingConfig.values()).filter(config -> kv[0].equals(config.key())).findFirst().map(config -> {
            final var clazz = parseType(kv[1].contains(",") ? "string" : kv[1]);
            if (clazz != null && (!clazz.equals(config.type()) && (!config.type().equals(NatsStreamingConfig.SilentBoolean.class) && !clazz.equals(Boolean.class)))) {
                return format("%s != %s (%s)", ofNullable(config.type()).map(Class::getSimpleName).orElse(null), clazz.getSimpleName(), kv[1]);
            }
            return null;
        }).orElse(null);
        final boolean noneMatch = stream(NatsStreamingConfig.values()).noneMatch(config -> kv[0].equals(config.key()) && kv[2].equals(config.description().split("\n")[0].trim()));
        if (noneMatch || typeMissmatch != null) {
            return "missing ["
                    + Stream.of((!hasKey ? "key" : ""),
                    (!hasDec ? "desc" : ""),
                    (typeMissmatch != null ? typeMissmatch : "")).filter(s -> !s.isEmpty()).collect(joining(", "))
                    + "] item ["
                    + String.join(", ", kv)
                    + "]";
        }
        return null;
    }

}
