// SPDX-License-Identifier: GPL-2.0-or-later
package org.local.hongguofilter;
import java.net.*;
import java.util.*;
import java.io.*;
import ip.*;

public final class ControlPacketTest {
    static int count;
    static void check(boolean ok,String text) { count++;if(!ok)throw new AssertionError(text); }
    public static void main(String[] args) throws Exception {
        // Valid ICMP echo to the virtual DNS: old readLoop would terminate on this packet.
        byte[] ping=new byte[36];ping[20]=8;ping[24]=0x12;ping[25]=0x34;ping[26]=0;ping[27]=1;
        for(int i=28;i<ping.length;i++)ping[i]=(byte)i;
        int c=CheckSum.chkSum(ping,20,ping.length-20);ping[22]=(byte)(c>>>8);ping[23]=(byte)c;
        int[] client=IPPacket.ip2int(InetAddress.getByName("10.111.0.1")),server=IPPacket.ip2int(InetAddress.getByName("10.111.0.2"));
        IPPacket.createIPPacket(ping,0,ping.length,4,64,1,client,server);
        check(PacketCodec.protocol(ping,ping.length)==1,"ICMP classified as control");
        byte[] reply=PacketCodec.echoReply(ping,ping.length);
        check(reply!=null && reply[20]==0,"echo reply");
        check(CheckSum.chkSum(reply,20,reply.length-20)==0,"ICMP checksum");
        IPPacket ip=new IPPacket(reply,0,reply.length);
        check(ip.checkCheckSum()==0,"IP checksum");
        check(Arrays.equals(ip.getSourceIP(),server) && Arrays.equals(ip.getDestIP(),client),"swap addresses");
        check(Arrays.equals(Arrays.copyOfRange(ping,24,36),Arrays.copyOfRange(reply,24,36)),"echo identifier and payload");
        ping[30]^=1;check(PacketCodec.echoReply(ping,ping.length)==null,"corrupt ICMP ignored");
        byte[] dns=CoreTest.query("example.com",1),ordinary=new byte[dns.length+28];System.arraycopy(dns,0,ordinary,28,dns.length);
        UDPPacket u=UDPPacket.createUDPPacket(ordinary,0,ordinary.length,4);u.updateHeader(64,17,client,server);u.updateHeader(12345,53);
        byte[] options=new byte[ordinary.length+4];System.arraycopy(ordinary,0,options,0,20);System.arraycopy(ordinary,20,options,24,ordinary.length-20);
        options[0]=0x46;options[2]=(byte)(options.length>>>8);options[3]=(byte)options.length;
        options[20]=1;options[21]=1;options[22]=1;options[23]=1;options[10]=options[11]=0;
        c=CheckSum.chkSum(options,0,24);options[10]=(byte)(c>>>8);options[11]=(byte)c;
        check(Arrays.equals(PacketCodec.payload(PacketCodec.query(options,options.length)),dns),"IPv4 option headers normalized");
        byte[] tcp=new byte[40];IPPacket.createIPPacket(tcp,0,tcp.length,4,64,6,client,server);tcp[23]=53;
        check(PacketCodec.isTcpDns(tcp,tcp.length),"TCP DNS classified explicitly");
        tcp[32]=0x50;tcp[33]=2;java.nio.ByteBuffer.wrap(tcp).putInt(24,100);tcp[20]=0x12;tcp[21]=0x34;
        byte[] reset=PacketCodec.tcpReset(tcp,tcp.length);
        check(reset!=null && reset[33]==20 && java.nio.ByteBuffer.wrap(reset).getInt(28)==101,"SYN rejected with RST ACK");
        check(new IPPacket(reset,0,reset.length).checkCheckSum()==0,"TCP reset IPv4 checksum");
        byte[] pseudo=new byte[32];System.arraycopy(reset,12,pseudo,0,8);pseudo[9]=6;pseudo[11]=20;System.arraycopy(reset,20,pseudo,12,20);
        check(CheckSum.chkSum(pseudo,0,32)==0,"TCP reset checksum");
        tcp[33]=16;java.nio.ByteBuffer.wrap(tcp).putInt(28,500);reset=PacketCodec.tcpReset(tcp,tcp.length);
        check(reset[33]==4 && java.nio.ByteBuffer.wrap(reset).getInt(24)==500,"ACK rejected with sequence-correct RST");
        tcp[33]=4;check(PacketCodec.tcpReset(tcp,tcp.length)==null,"never reset a reset");
        tcp[23]=80;check(!PacketCodec.isTcpDns(tcp,tcp.length),"non-DNS TCP is not attributed as DNS");
        Random random=new Random(818);
        for(int i=0;i<50000;i++) {
            byte[] b=new byte[random.nextInt(256)];random.nextBytes(b);
            PacketCodec.echoReply(b,b.length);PacketCodec.protocol(b,b.length);PacketCodec.isTcpDns(b,b.length);PacketCodec.tcpReset(b,b.length);
            try{PacketCodec.query(b,b.length);}catch(IOException expected){}
        }
        check(true,"random control inputs bounded");
        System.out.println("CONTROL_REGRESSIONS="+count+"; CONTROL_FUZZ_INPUTS=50000; PHONE_TEST_REQUIRED");
    }
}
