// SPDX-License-Identifier: GPL-2.0-or-later
package org.local.hongguofilter;

/** Tunnel teardown is explicit and precedes optional cleanup; no lifecycle callback is required. */
public final class StopSequence {
    public interface Step { void run() throws Exception; }
    public static boolean close(Step tunnel,Step... cleanup) {
        boolean closed=false;
        try { tunnel.run(); closed=true; } catch (Exception failure) { /* Caller must display unconfirmed stop. */ }
        for (Step step:cleanup) {
            try { step.run(); } catch (Exception failure) { /* One cleanup failure must not skip others. */ }
        }
        return closed;
    }
    private StopSequence() {}
}
