package com.evently.auth.service;

import com.evently.auth.Session;
import com.evently.auth.dao.UserDao;
import com.evently.auth.model.Role;
import com.evently.auth.model.User;
import com.evently.core.db.Database;
import at.favre.lib.crypto.bcrypt.BCrypt;

import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Authentication and account registration business rules. */
public final class AuthService {
    private static final Logger LOGGER = Logger.getLogger(AuthService.class.getName());
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private final UserDao userDao;

    public AuthService(Database database) {
        userDao = new UserDao(database);
    }

    public AuthResult login(String usernameOrEmail, char[] password) {
        if (usernameOrEmail == null || usernameOrEmail.isBlank()) {
            return AuthResult.failure("Enter your username or e-mail.");
        }
        if (password == null || password.length == 0) {
            return AuthResult.failure("Enter your password.");
        }
        try {
            Optional<User> user = userDao.findByUsernameOrEmail(usernameOrEmail.trim());
            if (user.isEmpty()) {
                return AuthResult.failure("The username or password is incorrect.");
            }
            if (!user.get().active()) {
                return AuthResult.failure("This account is inactive.");
            }
            Optional<String> hash = userDao.passwordHash(usernameOrEmail.trim());
            if (hash.isEmpty()
                    || !BCrypt.verifyer().verify(password, hash.get()).verified) {
                return AuthResult.failure("The username or password is incorrect.");
            }
            Session.login(user.get());
            return AuthResult.success(user.get());
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to authenticate user.", exception);
            return AuthResult.failure("Could not connect to the account service.");
        } finally {
            java.util.Arrays.fill(password, '\0');
        }
    }

    public AuthResult registerOrganizer(
            String username, String email, String password, String fullName) {
        return register(username, email, password, fullName, Role.ORGANIZER);
    }

    public AuthResult registerAdministrator(
            String username, String email, String password, String fullName) {
        try {
            if (userDao.hasAdministrator()) {
                return AuthResult.failure("An administrator account already exists.");
            }
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to check administrator setup.", exception);
            return AuthResult.failure("Could not check first-run setup.");
        }
        return register(username, email, password, fullName, Role.ADMIN);
    }

    public boolean hasAdministrator() {
        try {
            return userDao.hasAdministrator();
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to check administrator account.", exception);
            throw new IllegalStateException("Could not check administrator setup.", exception);
        }
    }

    public void logout() {
        Session.logout();
    }

    private AuthResult register(
            String username, String email, String password,
            String fullName, Role role) {
        username = trim(username);
        email = trim(email);
        fullName = trim(fullName);
        if (!username.matches("^[A-Za-z0-9._-]{3,50}$")) {
            return AuthResult.failure("Username must contain 3–50 letters, numbers, dots, underscores, or dashes.");
        }
        if (!EMAIL_PATTERN.matcher(email).matches() || email.length() > 150) {
            return AuthResult.failure("Enter a valid e-mail address.");
        }
        if (fullName.isBlank() || fullName.length() > 100) {
            return AuthResult.failure("Enter a full name of at most 100 characters.");
        }
        if (password == null || password.length() < 8 || password.length() > 128) {
            return AuthResult.failure("Password must contain 8–128 characters.");
        }
        try {
            String hash = BCrypt.withDefaults().hashToString(12, password.toCharArray());
            User user = userDao.insert(username, email, hash, fullName, role);
            return AuthResult.success(user);
        } catch (SQLIntegrityConstraintViolationException exception) {
            return AuthResult.failure("That username or e-mail is already in use.");
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to create user account.", exception);
            return AuthResult.failure("Could not create the account.");
        }
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
