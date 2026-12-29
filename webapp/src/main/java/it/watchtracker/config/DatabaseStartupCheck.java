package it.watchtracker.config;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;

/**
 * UC-49 passo 2: appena creato il DataSource il server prova a collegarsi al database, prima di JPA. Se il
 * database non risponde l'avvio si interrompe con il messaggio di UC-49.1 (vedi DatabaseFailureAnalyzer).
 */
public class DatabaseStartupCheck implements BeanPostProcessor {

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (bean instanceof DataSource ds) {
            try (Connection c = ds.getConnection()) {
                c.isValid(5);
            } catch (SQLException e) {
                throw new DatabaseNonRaggiungibileException(e);
            }
        }
        return bean;
    }
}
