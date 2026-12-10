package com.evently.auth.service;

import com.evently.auth.model.User;

/** Structured authentication operation result. */
public record AuthResult(boolean successful, User user, String message) {
    public static AuthResult success(User user) {
        return new AuthResult(true, user, null);
    }

    public static AuthResult failure(String message) {
        return new AuthResult(false, null, message);
    }
}
