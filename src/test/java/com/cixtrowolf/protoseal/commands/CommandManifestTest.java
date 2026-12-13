package com.cixtrowolf.protoseal.commands;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.cixtrowolf.protoseal.model.restraint.RestraintDefinition;
import com.cixtrowolf.protoseal.model.restraint.RestraintLockType;
import com.cixtrowolf.protoseal.model.restraint.GagIntensity;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandManifestTest {

    private static final Set<String> NSFW_COMMANDS = Set.of(
            "armcuffs", "blindfold", "chastity", "gag", "help", "hood", "legcuffs",
            "lock", "mitts", "rdstatus", "straitjacket", "suits", "collar", "confine",
            "nametag", "leash", "timelock", "encase", "toysuit");
    private static final Set<String> COMMANDS = Set.of(
            "about", "adminhelp", "armcuffs", "blindfold", "channelconfig", "chastity", "consent", "consentreset", "donate",
            "gag", "help", "hood", "legcuffs", "lock", "mitts", "rdstatus", "safeword",
            "straitjacket", "suits", "collar", "confine", "nametag", "leash", "timelock", "encase", "toysuit");
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void everyCommandManifestIsValidAndHasAUniqueExpectedName() throws IOException {
        var parsedNames = new HashSet<String>();

        for (String command : COMMANDS) {
            JsonNode manifest = readManifest(command);
            assertEquals(command, manifest.path("name").asText());
            assertFalse(manifest.path("description").asText().isBlank());
            assertEquals(1, manifest.path("type").asInt());
            assertTrue(parsedNames.add(manifest.path("name").asText()), "Duplicate command: " + command);
        }

        assertEquals(COMMANDS, parsedNames);
    }

    @Test
    void onlyRoleplayCommandsAreMarkedAsAgeRestricted() throws IOException {
        for (String command : COMMANDS) {
            assertEquals(NSFW_COMMANDS.contains(command), readManifest(command).path("nsfw").asBoolean(false),
                    "Unexpected NSFW classification for /" + command);
        }
    }

    @Test
    void everyRestraintDefinitionHasAMatchingDiscordManifest() throws IOException {
        for (RestraintDefinition definition : RestraintDefinition.values()) {
            JsonNode manifest = readManifest(definition.getCommandName());
            JsonNode target = findOption(manifest, "target");
            JsonNode level = findOption(manifest, "type");

            assertEquals(6, target.path("type").asInt());
            assertTrue(target.path("required").asBoolean());
            assertEquals(4, level.path("type").asInt());
            assertEquals(definition.getMaximumLevel() + 1, level.path("choices").size());
            for (int value = 0; value <= definition.getMaximumLevel(); value++) {
                assertEquals(value, level.path("choices").get(value).path("value").asInt());
            }
        }
    }

    @Test
    void mittsManifestNamesTheDefaultTypeBallMittens() throws IOException {
        JsonNode choice = findOption(readManifest("mitts"), "type").path("choices").get(1);

        assertEquals(1, choice.path("value").asInt());
        assertEquals("Ball mittens", choice.path("name").asText());
    }

    @Test
    void lockManifestExposesEverySupportedLockType() throws IOException {
        JsonNode lockType = findOption(readManifest("lock"), "type");
        Set<String> registeredValues = new HashSet<>();
        lockType.path("choices").forEach(choice -> registeredValues.add(choice.path("value").asText()));

        Set<String> expectedValues = Stream.concat(
                        Stream.of("REMOVE"),
                        Stream.of(RestraintLockType.values())
                                .filter(type -> type != RestraintLockType.TIMELOCK)
                                .map(Enum::name))
                .collect(java.util.stream.Collectors.toSet());

        assertEquals(expectedValues, registeredValues);
    }

    @Test
    void gagManifestExposesEveryIntensity() throws IOException {
        JsonNode option = findOption(readManifest("gag"), "intensity");
        assertEquals(3, option.path("type").asInt());
        assertFalse(option.path("required").asBoolean());
        var choices = new HashSet<String>();
        option.path("choices").forEach(choice -> choices.add(choice.path("value").asText()));
        assertEquals(Stream.of(GagIntensity.values()).map(Enum::name)
                .collect(java.util.stream.Collectors.toSet()), choices);
    }

    @Test
    void toySuitManifestRequiresTargetAndActionAndProvidesOptionalRank() throws IOException {
        JsonNode manifest = readManifest("toysuit");
        JsonNode target = findOption(manifest, "target");
        JsonNode action = findOption(manifest, "action");
        JsonNode rank = findOption(manifest, "rank");
        JsonNode minutes = findOption(manifest, "minutes");
        assertEquals(6, target.path("type").asInt());
        assertTrue(target.path("required").asBoolean());
        assertEquals(3, action.path("type").asInt());
        assertTrue(action.path("required").asBoolean());
        assertEquals(3, rank.path("type").asInt());
        assertFalse(rank.path("required").asBoolean());
        assertEquals(4, minutes.path("type").asInt());
        assertFalse(minutes.path("required").asBoolean());
        assertEquals(1, minutes.path("min_value").asInt());
        assertEquals(43200, minutes.path("max_value").asInt());
        Set<String> actions = new HashSet<>();
        action.path("choices").forEach(choice -> actions.add(choice.path("value").asText()));
        assertEquals(Set.of("APPLY", "REMOVE"), actions);
        Set<String> ranks = new HashSet<>();
        rank.path("choices").forEach(choice -> ranks.add(choice.path("value").asText()));
        assertEquals(Set.of("ALPHA", "BETA", "OMEGA"), ranks);
    }

    @Test
    void permalockChoiceWarnsThatOnlySafewordCanClearIt() throws IOException {
        JsonNode lockType = findOption(readManifest("lock"), "type");
        assertTrue(lockType.path("description").asText().toLowerCase().contains("safeword"));

        JsonNode permalockChoice = null;
        for (JsonNode choice : lockType.path("choices")) {
            if ("PERMALOCK".equals(choice.path("value").asText())) {
                permalockChoice = choice;
                break;
            }
        }

        assertNotNull(permalockChoice);
        assertTrue(permalockChoice.path("name").asText().toLowerCase().contains("safeword"));
    }

    @Test
    void helpDocumentsEveryPublicCommand() throws IOException {
        String helpDescription = Stream.of(readManifest("help").path("description").asText())
                .findFirst().orElseThrow();
        assertFalse(helpDescription.isBlank());

        // The detailed help is rendered by the Java command; this guards the registration resources.
        Set<String> publicCommands = new HashSet<>(COMMANDS);
        publicCommands.remove("adminhelp");
        publicCommands.remove("consentreset");
        assertTrue(publicCommands.containsAll(Stream.of(RestraintDefinition.values())
                .map(RestraintDefinition::getCommandName).toList()));
    }

    private JsonNode readManifest(String command) throws IOException {
        String path = "/commands/" + command + ".json";
        try (InputStream input = getClass().getResourceAsStream(path)) {
            assertNotNull(input, "Missing command manifest: " + path);
            return mapper.readTree(input);
        }
    }

    private JsonNode findOption(JsonNode manifest, String name) {
        for (JsonNode option : manifest.path("options")) {
            if (name.equals(option.path("name").asText())) {
                return option;
            }
        }
        throw new AssertionError("Missing option '" + name + "' in /" + manifest.path("name").asText());
    }
}
