// SPDX-License-Identifier: GPL-2.0-or-later
package org.local.hongguofilter;
public final class HandoverTest {
    static int count;
    static void check(boolean v,String label){count++;if(!v)throw new AssertionError(label);}
    public static void main(String[] args){
        HandoverPolicy p=new HandoverPolicy();p.changed(1000,false);
        check(p.transitioning(2000),"missing network is a transition");
        for(int i=0;i<10000;i++)check(!p.failure(1000+i,false),"offline failure burst must not stop");
        check(!p.failure(86400000,false),"long offline wait does not discard user request");
        p.changed(86401000,true);
        for(int i=0;i<100;i++)check(!p.failure(86401001+i,true),"mobile validation grace is time based, not count based");
        check(!p.failure(86445000,true),"within grace");
        p.success();check(!p.failure(86447000,true),"a success resets the persistent-failure clock");
        check(p.transitioning(86447001),"first DNS failure also permits bounded transition retry");
        check(!p.failure(86491999,true),"full failure duration required");
        check(p.failure(86492000,true),"persistent usable-network DNS failure still exits safely");
        p.changed(90000000,true);check(!p.failure(90000000,true),"return to Wi-Fi gets new grace");
        check(p.transitioning(90044999),"boundary before 45s");check(!p.transitioning(90045000),"boundary after 45s");
        p.changed(91000000,false);p.success();check(p.transitioning(91010000),"late success does not erase change grace");
        System.out.println("HANDOVER_ASSERTIONS="+count+"; REAL_WIFI_5G_PHONE_TEST_REQUIRED");
    }
}
