package com.cixtrowolf.protoseal.commands.help;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;

@Service
public class VersionService {
    private static final Logger LOGGER = LoggerFactory.getLogger(VersionService.class);
    private static final URI LATEST_RELEASE = URI.create(
            "https://api.github.com/repos/cixxywuffie/Protoseal-Bot/releases/latest");
    private static final String RELEASE_URL = "https://github.com/cixxywuffie/Protoseal-Bot/releases/tag/";
    private static final Pattern VERSION = Pattern.compile("^v(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)$");

    private final String currentVersion;
    private final Mono<UpdateCheck> updateCheck;

    public VersionService() {
        this(readCurrentVersion(), githubReleaseFetcher(new ObjectMapper()));
    }

    VersionService(String currentVersion, Supplier<Mono<String>> fetchLatest) {
        this.currentVersion = currentVersion;
        this.updateCheck = Mono.defer(fetchLatest)
                .map(latest -> compare(currentVersion, latest))
                .doOnError(error -> LOGGER.warn("Could not check the latest ProtoSeal release: {}", error.toString()))
                .onErrorReturn(new UpdateCheck(null, "Update check unavailable."))
                .cache(result -> result.latestVersion() == null ? Duration.ofMinutes(5) : Duration.ofHours(6),
                        error -> Duration.ZERO, () -> Duration.ZERO);
    }

    public String currentVersion() {
        return currentVersion;
    }

    public Mono<UpdateCheck> checkForUpdates() {
        return updateCheck;
    }

    private static String readCurrentVersion() {
        return readCurrentVersion(new ClassPathResource("protoseal-version.txt"));
    }

    static String readCurrentVersion(Resource resource) {
        if (!resource.exists()) {
            return "Development";
        }
        try (var input = resource.getInputStream()) {
            String value = new String(input.readAllBytes(), StandardCharsets.UTF_8).trim();
            if (parseVersion(value).isPresent()) {
                return value;
            }
            if ("development".equals(value)) {
                return "Development";
            }
            LOGGER.warn("Invalid embedded ProtoSeal version");
        } catch (IOException error) {
            LOGGER.warn("Could not read the embedded ProtoSeal version", error);
        }
        return "Unknown";
    }

    private static Supplier<Mono<String>> githubReleaseFetcher(ObjectMapper mapper) {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        HttpRequest request = HttpRequest.newBuilder(LATEST_RELEASE)
                .timeout(Duration.ofSeconds(8))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "ProtoSeal-update-check")
                .GET().build();
        return () -> Mono.fromFuture(client.sendAsync(request, HttpResponse.BodyHandlers.ofString()))
                .flatMap(response -> Mono.fromCallable(() -> parseRelease(response.statusCode(), response.body(), mapper)))
                .timeout(Duration.ofSeconds(10));
    }

    static String parseRelease(int status, String body, ObjectMapper mapper) throws IOException {
        if (status != 200) {
            throw new IOException("GitHub returned HTTP " + status);
        }
        JsonNode release = mapper.readTree(body);
        if (release == null || !release.path("tag_name").isTextual()
                || !release.path("draft").isBoolean() || release.path("draft").asBoolean()
                || !release.path("prerelease").isBoolean() || release.path("prerelease").asBoolean()) {
            throw new IOException("GitHub returned an invalid release");
        }
        String version = release.path("tag_name").asText();
        if (parseVersion(version).isEmpty()) {
            throw new IOException("GitHub returned an unsupported release tag");
        }
        return version;
    }

    static UpdateCheck compare(String current, String latest) {
        Version latestVersion = parseVersion(latest)
                .orElseThrow(() -> new IllegalArgumentException("Invalid latest release version"));
        Optional<Version> installed = parseVersion(current);
        if (installed.isEmpty()) {
            return new UpdateCheck(latest, "Development or unknown version; comparison unavailable.");
        }
        int comparison = installed.get().compareTo(latestVersion);
        if (comparison < 0) {
            return new UpdateCheck(latest, "Update available: [" + latest + "](" + RELEASE_URL + latest + ")");
        }
        return new UpdateCheck(latest, comparison == 0 ? "Up to date." : "Newer than the latest stable release.");
    }

    private static Optional<Version> parseVersion(String value) {
        if (value == null || value.length() > 100) {
            return Optional.empty();
        }
        var matcher = VERSION.matcher(value);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        return Optional.of(new Version(new BigInteger(matcher.group(1)), new BigInteger(matcher.group(2)),
                new BigInteger(matcher.group(3))));
    }

    public record UpdateCheck(String latestVersion, String message) { }

    private record Version(BigInteger major, BigInteger minor, BigInteger patch) implements Comparable<Version> {
        @Override
        public int compareTo(Version other) {
            int majorComparison = major.compareTo(other.major);
            if (majorComparison != 0) return majorComparison;
            int minorComparison = minor.compareTo(other.minor);
            return minorComparison != 0 ? minorComparison : patch.compareTo(other.patch);
        }
    }
}
