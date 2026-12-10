// SPDX-License-Identifier: GPL-2.0-or-later
package org.local.hongguofilter;

/** Monotonic-time handover grace; traffic volume alone can never terminate a transition. */
public final class HandoverPolicy {
    public static final long GRACE_MS=45000;
    private long graceUntil,firstFailure=-1;
    private boolean missing;
    public synchronized void changed(long now,boolean available) {
        graceUntil=now+GRACE_MS; firstFailure=-1; missing=!available;
    }
    public synchronized void success() { firstFailure=-1; missing=false; }
    public synchronized boolean failure(long now,boolean available) {
        if (!available) { missing=true;firstFailure=-1;return false; }
        missing=false;
        if (firstFailure<0) firstFailure=now;
        return now>=graceUntil && now-firstFailure>=GRACE_MS;
    }
    public synchronized boolean transitioning(long now) { return missing || now<graceUntil || (firstFailure>=0 && now-firstFailure<GRACE_MS); }
}
