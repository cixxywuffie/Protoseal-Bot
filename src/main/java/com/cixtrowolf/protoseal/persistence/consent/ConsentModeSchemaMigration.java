package com.cixtrowolf.protoseal.persistence.consent;

import jakarta.persistence.EntityManagerFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.SQLException;
import java.util.Arrays;

/**
 * Upgrades stored consent modes. Hibernate's schema update never refreshes the CHECK constraint it generates
 * for enum columns, so an outdated one is dropped, and the removed SELF_ONLY mode becomes ASK.
 */
@Component
public class ConsentModeSchemaMigration implements InitializingBean {

    private static final Logger LOGGER = LoggerFactory.getLogger(ConsentModeSchemaMigration.class);

    private final JdbcTemplate jdbc;

    // The unused factory makes Spring finish Hibernate's schema update before this runs.
    public ConsentModeSchemaMigration(JdbcTemplate jdbc, EntityManagerFactory entityManagerFactory) {
        this.jdbc = jdbc;
    }

    @Override
    public void afterPropertiesSet() {
        dropOutdatedConstraint();
        int converted = jdbc.update("UPDATE consent_settings SET mode = 'ASK' WHERE mode = 'SELF_ONLY'");
        if (converted > 0) LOGGER.info("Converted {} self-only consent settings to ask", converted);
    }

    private void dropOutdatedConstraint() {
        var outdated = jdbc.queryForList("""
                        SELECT CONSTRAINT_NAME, CHECK_CLAUSE FROM INFORMATION_SCHEMA.CHECK_CONSTRAINTS
                        WHERE CONSTRAINT_SCHEMA = SCHEMA()
                        """).stream()
                .filter(row -> {
                    String clause = String.valueOf(row.get("CHECK_CLAUSE"));
                    return clause.contains("'EXPOSED'") && Arrays.stream(ConsentMode.values())
                            .anyMatch(mode -> !clause.contains("'" + mode.name() + "'"));
                })
                .map(row -> String.valueOf(row.get("CONSTRAINT_NAME")))
                .toList();
        if (outdated.isEmpty()) return;

        if (isH2()) {
            outdated.forEach(name -> jdbc.execute("ALTER TABLE consent_settings DROP CONSTRAINT \"" + name + "\""));
        } else {
            // MariaDB column constraints can only be removed by redefining the column.
            jdbc.execute("ALTER TABLE consent_settings MODIFY mode VARCHAR(16) NOT NULL");
        }
        LOGGER.info("Removed outdated consent mode database constraint");
    }

    private boolean isH2() {
        return Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) connection ->
                "H2".equals(connection.getMetaData().getDatabaseProductName())));
    }
}
