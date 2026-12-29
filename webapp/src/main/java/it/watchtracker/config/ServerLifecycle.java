package it.watchtracker.config;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

/** UC-49 e UC-50: messaggi sulla console all'avvio e all'arresto del server. */
@Configuration
public class ServerLifecycle {

    public static final String AVVIATO = "WatchTracker avviato";
    public static final String ARRESTATO = "WatchTracker arrestato";

    private static final Logger log = LoggerFactory.getLogger(ServerLifecycle.class);

    @Value("${server.port:8080}")
    private int port;

    /** Static: un BeanPostProcessor va registrato prima degli altri bean. */
    @Bean
    public static DatabaseStartupCheck databaseStartupCheck() {
        return new DatabaseStartupCheck();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void avviato() {
        log.info("{} su http://localhost:{}", AVVIATO, port);
    }

    /** Chiamato dopo l'arresto ordinato del server web (server.shutdown=graceful). */
    @PreDestroy
    public void arrestato() {
        log.info(ARRESTATO);
    }
}
