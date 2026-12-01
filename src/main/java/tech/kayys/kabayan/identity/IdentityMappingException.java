package tech.kayys.kabayan.identity;

/** Indicates that a trusted principal/scope cannot be mapped to a Runtime identity. */
public final class IdentityMappingException extends RuntimeException {
    public IdentityMappingException() {
        super("Runtime identity mapping unavailable");
    }

    public IdentityMappingException(Throwable cause) {
        super("Runtime identity mapping unavailable", cause);
    }
}
