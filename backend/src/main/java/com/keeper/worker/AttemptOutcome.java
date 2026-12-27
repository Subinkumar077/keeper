package com.keeper.worker;

public final class AttemptOutcome {

    public static final String SUCCEEDED = "succeeded";
    public static final String FAILED = "failed";
    public static final String TIMEOUT = "timeout";
    public static final String RECOVERED_FROM_LEASE = "recovered_from_lease";

    private AttemptOutcome() {
    }
}
