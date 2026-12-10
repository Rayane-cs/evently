package com.evently.auth.model;

import java.time.LocalDateTime;

/** Authenticated application user. Password hashes are not part of this model. */
public record User(
        Integer id,
        String username,
        String email,
        String fullName,
        Role role,
        boolean active,
        LocalDateTime createdAt) {
}
