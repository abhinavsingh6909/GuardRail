
package io.github.abhinavsingh6909.guardrail.exception;

public class ProviderException extends RuntimeException {

    public enum Reason {
        RATE_LIMITED,
        UNAVAILABLE,
        INTERRUPTED
    }

    private final Reason reason;

    public ProviderException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
