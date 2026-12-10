// SPDX-License-Identifier: GPL-2.0-or-later
package org.local.hongguofilter;
import java.io.*;
import java.util.*;
import java.net.*;
import ip.*;

/** Host tests exercise actual APK codec source; they are not Android/VPN tests. */
public class CoreTest {
    static int count=0;
    static void check(boolean ok,String label) {count++;if(!ok)throw new AssertionError(label);}
    static byte[] query(String host,int type) throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(bytes);
        out.writeShort(0x1234);out.writeShort(0x100);out.writeShort(1);out.write(new byte[6]);
        for(String label:host.split("\\.")){byte[] b=label.getBytes("US-ASCII");out.writeByte(b.length);out.write(b);}
        out.writeByte(0);out.writeShort(type);out.writeShort(1);return bytes.toByteArray();
    }
    public static void main(String[] args) throws Exception {
        DnsCodec c=new DnsCodec(new FileInputStream(args[0]));
        for(String rule:new String[]{"ads3-normal.zijieapi.com","ads5-normal.zijieapi.com","api-access.pangolin-sdk-toutiao.com","api-access.pangolin-sdk-toutiao1.com"}){
            check(c.blocked(rule),"exact");check(c.blocked("child."+rule),"subdomain");
            check(c.blocked(rule.toUpperCase(Locale.ROOT)),"case");
            check(!c.blocked("bad"+rule),"prefix boundary");check(!c.blocked(rule+".example.com"),"suffix boundary");
            for(int type:new int[]{1,28,65}){
                byte[] q=query(rule,type);DnsCodec.Question parsed=DnsCodec.parse(q);
                check(parsed.host.equals(rule),"parse");byte[] reply=DnsCodec.error(q,parsed,3);
                check((reply[3]&15)==3 && DnsCodec.u16(reply,6)==0,"NXDOMAIN");
                check(DnsCodec.validResponse(q,reply),"response validation");
                reply[0]++;check(!DnsCodec.validResponse(q,reply),"wrong ID");
            }
        }
        for(String host:new String[]{"example.com","apple.com","github.com","v6-dy.ixigua.com","api5-normal-lq.toutiaoapi.com","zijieapi.com","smtp.example.com","imap.example.com"}) check(!c.blocked(host),"normal domain "+host);
        byte[] q=query("example.com",1);byte[] dns=DnsCodec.error(q,DnsCodec.parse(q),2);
        byte[] raw=new byte[28+q.length];System.arraycopy(q,0,raw,28,q.length);
        UDPPacket p=UDPPacket.createUDPPacket(raw,0,raw.length,4);
        p.updateHeader(64,17,IPPacket.ip2int(InetAddress.getByName("10.111.0.1")),IPPacket.ip2int(InetAddress.getByName("10.111.0.2")));
        p.updateHeader(45678,53);UDPPacket parsed=PacketCodec.query(raw,raw.length);
        check(Arrays.equals(q,PacketCodec.payload(parsed)),"packet payload");
        byte[] resp=PacketCodec.reply(parsed,dns);UDPPacket response=new UDPPacket(resp,0,resp.length);
        check(response.checkCheckSum()==0,"UDP checksum");check(new IPPacket(resp,0,resp.length).checkCheckSum()==0,"IPv4 checksum");
        check(response.getDestPort()==45678 && response.getSourcePort()==53,"ports reversed");
        check(IPPacket.int2ip(response.getSourceIP()).getHostAddress().equals("10.111.0.2"),"addresses reversed");
        byte[] wrong=raw.clone();wrong[9]=6;boolean rejected=false;
        try {PacketCodec.query(wrong,wrong.length);}catch(IOException e){rejected=true;}check(rejected,"unsupported TCP rejected");
        wrong=raw.clone();wrong[6]=0x20;rejected=false;
        try {PacketCodec.query(wrong,wrong.length);}catch(IOException e){rejected=true;}check(rejected,"fragment rejected");
        byte[] compression=q.clone();compression[12]=(byte)0xc0;compression[13]=12;rejected=false;
        try {DnsCodec.parse(compression);}catch(IOException e){rejected=true;}check(rejected,"compression loop rejected");
        Random random=new Random(42);
        for(int i=0;i<50000;i++){
            byte[] b=new byte[random.nextInt(256)];random.nextBytes(b);
            try {DnsCodec.parse(b);}catch(IOException expected){}
            try {PacketCodec.query(b,b.length);}catch(IOException expected){}
        }
        check(true,"50000 malformed/random packets did not crash parsers");
        System.out.println("HOST_CORE_CHECKS="+count+"; FUZZ_INPUTS=50000; PHONE_TEST_REQUIRED");
    }
}
