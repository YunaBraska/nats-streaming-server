package berlin.yuna.natsserver.config;

import berlin.yuna.natsserver.UpstreamApi;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Tag("UnitTest")
@DisplayName("Nats version generator")
class NatsStreamingVersionTest {

    @Test
    void generateVersionsTest() throws IOException {
        writeVersions(readTags(UpstreamApi.get("/git/refs/tags/")));
    }

    private static void writeVersions(final List<String> tags) throws IOException {
        final String className = NatsStreamingVersion.class.getSimpleName();
        Files.writeString(
                Path.of(System.getProperty("user.dir"), "src/main/java/berlin/yuna/natsserver/config/" + className + ".java"),
                "package berlin.yuna.natsserver.config;\n\n"
                        + "public enum " + className + " {\n\n"
                        + toEnum(tags)
                        + "\n\n    final String value;\n\n" +
                        "    " + className + "(final String value) {\n" +
                        "        this.value = value;\n" +
                        "    }\n\n" +
                        "    public String value() {\n" +
                        "        return value;\n" +
                        "    }"
                        + "\n}\n"
        );
    }

    private static List<String> readTags(final String json) {
        final List<String> tags = new ArrayList<>();

        int startIndex;
        int endIndex = 0;
        while (endIndex != -1) {
            final String tagPattern = "\"refs/tags/";
            startIndex = json.indexOf(tagPattern, endIndex);
            if (startIndex == -1) {
                break;
            }
            startIndex += tagPattern.length();
            endIndex = json.indexOf("\"", startIndex);
            tags.add(json.substring(startIndex, endIndex));
        }
        return tags;
    }

    private static String toEnum(final List<String> tags) {
        return tags.stream().map(NatsStreamingVersionTest::toEnum).sorted(Collections.reverseOrder()).limit(100).collect(Collectors.joining(",\n", "", ";"));
    }

    private static String toEnum(final String tag) {
        return "    " + tag.toUpperCase().replaceAll("[^\\w\\d]", "_") + "(\"" + tag + "\")";
    }
}
