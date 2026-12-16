package it.watchtracker.user;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** All'avvio assegna i ruoli di local.properties agli utenti già registrati (utile con MySQL). */
@Component
public class RoleInitializer implements ApplicationRunner {

    private final UserRepository users;
    private final RoleProperties roles;

    public RoleInitializer(UserRepository users, RoleProperties roles) {
        this.users = users;
        this.roles = roles;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (User u : users.findAll()) {
            User.Role role = roles.roleOf(u.getNickname());
            if (role != null && u.getRole() != role) {
                u.setRole(role);
            }
        }
    }
}
