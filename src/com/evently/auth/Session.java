package com.evently.auth;

import com.evently.auth.model.User;

import java.util.Optional;

/** Process-wide authenticated user state. */
public final class Session {
    private static volatile User currentUser;

    private Session() {
    }

    public static synchronized void login(User user) {
        if (user == null) {
            throw new IllegalArgumentException("A user is required.");
        }
        currentUser = user;
    }

    public static synchronized void logout() {
        currentUser = null;
    }

    public static Optional<User> current() {
        return Optional.ofNullable(currentUser);
    }

    public static boolean isAuthenticated() {
        return currentUser != null;
    }
}
