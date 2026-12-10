package com.evently.auth;

import com.evently.auth.model.Role;
import com.evently.auth.model.User;
import com.evently.auth.service.AuthResult;
import com.evently.auth.service.AuthService;
import com.evently.core.db.Database;

import java.time.LocalDateTime;
import java.util.UUID;

/** Test-only administrator session setup for service permission checks. */
public final class TestAuth {
    private TestAuth() {
    }

    public static void signIn(Database database) {
        AuthService auth = new AuthService(database);
        if (!auth.hasAdministrator()) {
            String suffix = UUID.randomUUID().toString().replace("-", "");
            AuthResult result = auth.registerAdministrator(
                    "testadmin_" + suffix.substring(0, 12),
                    suffix + "@example.com",
                    "TestPassword123!",
                    "Test Administrator");
            if (result.successful()) {
                Session.login(result.user());
                return;
            }
        }
        Session.login(new User(
                1, "testadmin", "testadmin@example.com", "Test Administrator",
                Role.ADMIN, true, LocalDateTime.now()));
    }
}
