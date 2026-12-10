// SPDX-License-Identifier: GPL-2.0-or-later
package org.local.hongguofilter;
import java.util.*;
import java.io.*;

public class StopSequenceTest {
    static int count;
    static void check(boolean ok,String text) {count++;if(!ok)throw new AssertionError(text);}
    public static void main(String[] args) throws Exception {
        List<String> order=new ArrayList<>();
        boolean closed=StopSequence.close(()->order.add("tunnel"),()->order.add("callback"),()->order.add("sockets"),()->order.add("workers"));
        check(closed,"normal stop");check(order.equals(Arrays.asList("tunnel","callback","sockets","workers")),"tunnel closes first");
        order.clear();closed=StopSequence.close(()->order.add("tunnel"),()->{order.add("callback");throw new IllegalArgumentException("already unregistered");},()->order.add("sockets"),()->order.add("workers"));
        check(closed,"callback failure cannot prevent tunnel close");check(order.equals(Arrays.asList("tunnel","callback","sockets","workers")),"remaining cleanup survives callback failure");
        order.clear();closed=StopSequence.close(()->{throw new IOException("close failed");},()->order.add("sockets"),()->order.add("workers"));
        check(!closed,"failed tunnel close is not success");check(order.equals(Arrays.asList("sockets","workers")),"other cleanup still runs");
        order.clear();closed=StopSequence.close(()->order.add("tunnel"),()->{throw new RuntimeException();},()->{throw new IOException();},()->order.add("final"));
        check(closed && order.contains("final"),"each cleanup independent");
        java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newSingleThreadExecutor();
        closed=StopSequence.close(()->{},()->pool.shutdownNow());check(closed && pool.isShutdown(),"worker executor stopped");
        boolean[] resource={true}; // Destruction callback deliberately never invoked, matching a bound service.
        closed=StopSequence.close(()->resource[0]=false);check(closed && !resource[0],"explicit close does not require onDestroy");
        closed=StopSequence.close(()->{});check(closed,"stopping before tunnel exists");
        System.out.println("STOP_REGRESSIONS="+count+"; PHONE_RESTORE_TEST_REQUIRED");
    }
}
