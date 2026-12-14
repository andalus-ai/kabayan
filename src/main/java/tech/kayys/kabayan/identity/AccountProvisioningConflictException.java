package tech.kayys.kabayan.identity;
/** Raised when provisioning would rebind an existing identity or identifier. */
public final class AccountProvisioningConflictException extends RuntimeException {
    public AccountProvisioningConflictException() {
        super("Account provisioning conflicts with existing identity or ownership state");
    }
}
