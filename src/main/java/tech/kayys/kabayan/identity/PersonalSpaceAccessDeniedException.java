package tech.kayys.kabayan.identity;

/** Indicates that a principal has no authorized access to the requested space. */
public final class PersonalSpaceAccessDeniedException extends RuntimeException {
    public PersonalSpaceAccessDeniedException() {
        super("Personal-space access denied");
    }
}
