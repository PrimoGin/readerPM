package com.sonhoang.pikpakreader;

/**
 * What a failed try of a download leads to. A try that got further does not count: a link that runs out every
 * few minutes would otherwise use up the tries of a long film (24/12 test build: dead after 8). Offline tries do
 * not count either. Kept apart from DownloadService so the tests in tools/tests/hls can run it.
 */
final class RetryRule {
    static final int AGAIN = 0, HOLD = 1, FAIL = 2;

    private RetryRule() { }

    /**
     * {@code tries}: tries without progress so far. Returns {decision, tries after it}: AGAIN (shortly), HOLD
     * (stopped, what was saved is kept for Tiếp tục or a new link) or FAIL.
     */
    static int[] after(int tries, int max, boolean net, boolean progressed, boolean online, boolean keepable) {
        if (!net) return new int[]{FAIL, tries};
        if (progressed) return new int[]{AGAIN, 0};
        if (tries < max) return new int[]{AGAIN, online ? tries + 1 : tries};
        return new int[]{keepable ? HOLD : FAIL, tries};
    }
}
