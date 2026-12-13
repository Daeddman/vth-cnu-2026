package ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.persistence;

import org.jdbi.v3.core.Jdbi;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

// перевіряє з'єднання з PostgreSQL для /health
@Singleton
public class DatabaseHealth {

    private static final Logger log = LoggerFactory.getLogger(DatabaseHealth.class);

    private final Jdbi jdbi;

    @Inject
    public DatabaseHealth(Jdbi jdbi) {
        this.jdbi = jdbi;
    }

    public boolean isUp() {
        try {
            jdbi.withHandle(handle -> handle.createQuery("SELECT 1").mapTo(Integer.class).one());
            return true;
        } catch (Exception e) {
            log.warn("health - database is not available: {}", e.getMessage());
            return false;
        }
    }
}
