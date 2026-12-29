package it.watchtracker.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.jdbc.datasource.AbstractDataSource;

/** UC-49 e UC-49.1: controllo del database all'avvio. */
class ServerStartupTest {

    private static final class DatabaseSpento extends AbstractDataSource {
        @Override
        public java.sql.Connection getConnection() throws SQLException {
            throw new SQLException("Connection refused");
        }

        @Override
        public java.sql.Connection getConnection(String user, String password) throws SQLException {
            return getConnection();
        }
    }

    @Test
    void uc49_1_databaseUnreachableStopsTheStartup() {
        DatabaseStartupCheck check = new DatabaseStartupCheck();
        assertThatThrownBy(() -> check.postProcessAfterInitialization(new DatabaseSpento(), "dataSource"))
                .isInstanceOf(DatabaseNonRaggiungibileException.class)
                .hasMessage("Database non raggiungibile: avvio interrotto");

        FailureAnalysis a = new DatabaseFailureAnalyzer()
                .analyze(new IllegalStateException(new DatabaseNonRaggiungibileException(new SQLException())));
        assertThat(a.getDescription()).isEqualTo("Database non raggiungibile: avvio interrotto");
        assertThat(a.getAction()).isEqualTo(DatabaseFailureAnalyzer.AZIONE);
    }

    @Test
    void otherBeansAreNotChecked() {
        Object bean = new Object();
        assertThat(new DatabaseStartupCheck().postProcessAfterInitialization(bean, "altro")).isSameAs(bean);
    }
}
