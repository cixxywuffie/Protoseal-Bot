package com.cixtrowolf.protoseal.commands.help;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionServiceTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void readsEmbeddedVersionAndIdentifiesDevelopmentBuilds() {
        assertEquals("v1.2.3", VersionService.readCurrentVersion(resource("v1.2.3\n")));
        assertEquals("Development", VersionService.readCurrentVersion(resource("development\n")));
        assertEquals("Development", VersionService.readCurrentVersion(
                new ClassPathResource("missing-protoseal-version.txt")));
        assertEquals("Unknown", VersionService.readCurrentVersion(resource("v1.2.3-SNAPSHOT")));
    }

    private ByteArrayResource resource(String text) {
        return new ByteArrayResource(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void comparesStableVersionsNumerically() {
        assertTrue(VersionService.compare("v1.9.9", "v1.10.0").message().contains("Update available"));
        assertEquals("Up to date.", VersionService.compare("v1.10.0", "v1.10.0").message());
        assertEquals("Newer than the latest stable release.",
                VersionService.compare("v2.0.0", "v1.10.0").message());
    }

    @Test
    void doesNotCompareDevelopmentOrInvalidInstalledVersions() {
        assertTrue(VersionService.compare("Development", "v1.2.3").message().contains("comparison unavailable"));
        assertTrue(VersionService.compare("v1.2.3-SNAPSHOT", "v1.2.3").message()
                .contains("comparison unavailable"));
    }

    @Test
    void validatesReleaseResponse() throws IOException {
        assertEquals("v1.2.3", VersionService.parseRelease(200,
                "{\"tag_name\":\"v1.2.3\",\"draft\":false,\"prerelease\":false}", mapper));
        assertThrows(IOException.class, () -> VersionService.parseRelease(403, "{}", mapper));
        assertThrows(IOException.class, () -> VersionService.parseRelease(200,
                "{\"tag_name\":\"v1.2.3\",\"draft\":false,\"prerelease\":true}", mapper));
        assertThrows(IOException.class, () -> VersionService.parseRelease(200,
                "{\"tag_name\":\"v1.2.3-rc1\",\"draft\":false,\"prerelease\":false}", mapper));
        assertThrows(IOException.class, () -> VersionService.parseRelease(200, "{}", mapper));
    }

    @Test
    void cachesSuccessfulChecksAndShowsTheReleaseLink() {
        AtomicInteger requests = new AtomicInteger();
        VersionService service = new VersionService("v1.0.0", () -> {
            requests.incrementAndGet();
            return Mono.just("v1.2.3");
        });

        var result = service.checkForUpdates().block();
        assertEquals("v1.2.3", result.latestVersion());
        assertTrue(result.message().contains("/releases/tag/v1.2.3"));
        service.checkForUpdates().block();
        assertEquals(1, requests.get());
    }

    @Test
    void reportsUnavailableWhenTheCheckFails() {
        VersionService service = new VersionService("v1.0.0",
                () -> Mono.error(new IOException("network unavailable")));

        var result = service.checkForUpdates().block();
        assertEquals("Update check unavailable.", result.message());
        assertFalse(result.message().contains("Up to date"));
    }
}
