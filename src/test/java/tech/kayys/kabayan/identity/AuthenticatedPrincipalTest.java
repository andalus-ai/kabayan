package tech.kayys.kabayan.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class AuthenticatedPrincipalTest {

    @Test
    void trimsIssuerAndSubjectWithoutChangingTheirIdentityPair() {
        AuthenticatedPrincipal principal = new AuthenticatedPrincipal(" https://id.example ", " user-42 ");

        assertEquals("https://id.example", principal.issuer());
        assertEquals("user-42", principal.subject());
    }

    @Test
    void rejectsBlankIssuerOrSubject() {
        assertThrows(IllegalArgumentException.class,
                () -> new AuthenticatedPrincipal(" ", "user-42"));
        assertThrows(IllegalArgumentException.class,
                () -> new AuthenticatedPrincipal("https://id.example", " "));
    }
}
