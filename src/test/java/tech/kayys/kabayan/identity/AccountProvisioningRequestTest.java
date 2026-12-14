package tech.kayys.kabayan.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class AccountProvisioningRequestTest {
    @Test
    void requiresAllTrustedProvisioningIdentifiers() {
        var principal = new AuthenticatedPrincipal("https://issuer.example", "subject-1");
        var request = new AccountProvisioningRequest(
                new OwnerId("owner-1"), principal, new PersonalSpaceId("space-1"));

        assertEquals("owner-1", request.ownerId().value());
        assertEquals(principal, request.principal());
        assertEquals("space-1", request.initialPersonalSpaceId().value());
        assertThrows(NullPointerException.class,
                () -> new AccountProvisioningRequest(null, principal, new PersonalSpaceId("space-1")));
        assertThrows(NullPointerException.class,
                () -> new AccountProvisioningRequest(new OwnerId("owner-1"), null, new PersonalSpaceId("space-1")));
        assertThrows(NullPointerException.class,
                () -> new AccountProvisioningRequest(new OwnerId("owner-1"), principal, null));
    }
}
