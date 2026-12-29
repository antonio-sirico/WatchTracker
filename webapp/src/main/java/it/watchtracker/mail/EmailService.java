package it.watchtracker.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Servizio e-mail (SDD: EmailService). Usato da UC-03, UC-36, UC-38 e UC-42. Se l'invio non riesce, o il server
 * SMTP non è configurato in local.properties, registra l'errore e restituisce false: chi lo chiama applica UC-C4.
 */
@Service
public class EmailService {

    /** UC-C4 in UC-36, UC-38 e UC-42: avviso per chi ha eseguito l'operazione. */
    public static final String NOT_SENT = "l'e-mail all'utente non è partita, la notifica resta disponibile nell'applicazione";

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final ObjectProvider<JavaMailSender> sender;
    private final String host;
    private final String from;

    public EmailService(ObjectProvider<JavaMailSender> sender,
                        @Value("${spring.mail.host:}") String host,
                        @Value("${watchtracker.mail.from:}") String from,
                        @Value("${spring.mail.username:}") String username) {
        this.sender = sender;
        this.host = host;
        this.from = from.isBlank() ? username : from;
    }

    public boolean send(String to, String subject, String text) {
        JavaMailSender mail = sender.getIfAvailable();
        if (host.isBlank() || mail == null) {
            log.warn("E-mail a {} non inviata: servizio e-mail non configurato in local.properties", to);
            return false;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        if (!from.isBlank()) {
            message.setFrom("WatchTracker <" + from + ">");
        }
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        try {
            mail.send(message);
            return true;
        } catch (MailException e) {
            log.error("E-mail a {} non inviata", to, e);
            return false;
        }
    }

    /** Indirizzo della webapp, per i collegamenti nelle e-mail: quello da cui è arrivata la richiesta. */
    public static String appUrl() {
        try {
            return ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
        } catch (IllegalStateException e) { // fuori da una richiesta HTTP, per esempio nei test di unità
            return "http://localhost:8080";
        }
    }
}
