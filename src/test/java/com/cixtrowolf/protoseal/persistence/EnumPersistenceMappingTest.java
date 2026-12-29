package com.cixtrowolf.protoseal.persistence;

import com.cixtrowolf.protoseal.persistence.consent.ConsentModeSchemaMigration;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
class EnumPersistenceMappingTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void extensibleEnumsAreStoredAsVarcharColumns() {
        assertEquals("CHARACTER VARYING", columnType("RESTRAINT_STATES", "LOCK_TYPE"));
        assertEquals("CHARACTER VARYING", columnType("CONSENT_SETTINGS", "MODE"));
        assertEquals("CHARACTER VARYING", columnType("CONSENT_SETTINGS", "GAG_INTENSITY"));
        assertEquals("CHARACTER VARYING", columnType("CONSENT_RESTRAINT_REQUESTS", "GAG_INTENSITY"));
    }

    @Test
    void oldConsentSchemaAcceptsNewModesAndSelfOnlyBecomesAsk() {
        // Recreate the constraint found in databases created before PUBLIC existed.
        jdbcTemplate.queryForList("""
                        SELECT CONSTRAINT_NAME FROM INFORMATION_SCHEMA.CHECK_CONSTRAINTS
                        WHERE CHECK_CLAUSE LIKE '%EXPOSED%'
                        """, String.class)
                .forEach(name -> jdbcTemplate.execute(
                        "ALTER TABLE consent_settings DROP CONSTRAINT \"" + name + "\""));
        jdbcTemplate.execute("""
                ALTER TABLE consent_settings ADD CHECK (mode IN ('SELF_ONLY','ASK','EXPOSED','OWNER','DISABLED'))
                """);
        jdbcTemplate.update("""
                INSERT INTO consent_settings (guild_id, user_id, mode, updated_at)
                VALUES ('g', 'old', 'SELF_ONLY', CURRENT_TIMESTAMP)
                """);

        new ConsentModeSchemaMigration(jdbcTemplate, entityManagerFactory).afterPropertiesSet();

        assertEquals("ASK", jdbcTemplate.queryForObject(
                "SELECT mode FROM consent_settings WHERE user_id = 'old'", String.class));
        assertEquals(1, jdbcTemplate.update("""
                INSERT INTO consent_settings (guild_id, user_id, mode, updated_at)
                VALUES ('g', 'u', 'PUBLIC', CURRENT_TIMESTAMP)
                """));
    }

    private String columnType(String table, String column) {
        return jdbcTemplate.queryForObject("""
                SELECT DATA_TYPE
                FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_NAME = ? AND COLUMN_NAME = ?
                """, String.class, table, column);
    }
}
