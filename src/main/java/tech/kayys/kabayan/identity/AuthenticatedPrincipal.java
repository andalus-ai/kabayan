package tech.kayys.kabayan.identity;

import java.util.Objects;

/**
 * Stable identity assertion produced by a trusted authentication adapter.
 *
 * <p>The issuer and subject pair identifies a principal within an authentication
 * system. This value contains no bearer credentials or arbitrary token claims.
 * Its constructor does not authenticate a caller: only trusted edge code may
 * create it after successful credential verification.</p>
 */
public record AuthenticatedPrincipal(String issuer, String subject) {
    public AuthenticatedPrincipal {
        issuer = requireText(issuer, "issuer");
        subject = requireText(subject, "subject");
    }

    private static String requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        String normalized = value.trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return normalized;
    }
}
