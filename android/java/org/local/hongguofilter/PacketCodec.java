// SPDX-License-Identifier: GPL-2.0-or-later
package org.local.hongguofilter;
import java.io.IOException;
import java.util.Arrays;
import ip.IPPacket;
import ip.UDPPacket;
import ip.CheckSum;

/** Validate before passing packets into the upstream fixed-header codec. */
public final class PacketCodec {
    public static UDPPacket query(byte[] p, int n) throws IOException {
        if (n<20 || n>p.length || (p[0]>>>4 & 15)!=4 || DnsCodec.u16(p,2)!=n || (DnsCodec.u16(p,6)&0x3fff)!=0)
            throw new IOException("Unsupported IP packet");
        int header=(p[0]&15)*4;
        if (header<20 || header>60 || header+8>n) throw new IOException("Invalid IP header");
        if ((p[9]&255)!=17) throw new IOException("DNS transport is not UDP");
        if (DnsCodec.u16(p,header+2)!=53 || DnsCodec.u16(p,header+4)!=n-header || n<header+20) throw new IOException("Invalid UDP packet");
        // Only the synthetic DNS address is routed into this TUN.
        if ((p[16]&255)!=10 || (p[17]&255)!=111 || p[18]!=0 || p[19]!=2) throw new IOException("Invalid destination");
        byte[] normalized=new byte[n-header+20];
        System.arraycopy(p,0,normalized,0,20);
        System.arraycopy(p,header,normalized,20,n-header);
        normalized[0]=0x45; normalized[2]=(byte)(normalized.length>>>8); normalized[3]=(byte)normalized.length;
        normalized[10]=normalized[11]=0;
        int sum=CheckSum.chkSum(normalized,0,20); normalized[10]=(byte)(sum>>>8); normalized[11]=(byte)sum;
        return new UDPPacket(normalized,0,normalized.length);
    }
    /** Reply to the OS's ICMP echo probe without treating control packets as DNS. */
    public static byte[] echoReply(byte[] p,int n) {
        if (n<28 || n>p.length || (p[0]&255)!=0x45 || (p[9]&255)!=1 || DnsCodec.u16(p,2)!=n || (DnsCodec.u16(p,6)&0x3fff)!=0 || p[20]!=8 || p[21]!=0) return null;
        if ((p[16]&255)!=10 || (p[17]&255)!=111 || p[18]!=0 || p[19]!=2 || CheckSum.chkSum(p,20,n-20)!=0) return null;
        byte[] out=Arrays.copyOf(p,n);out[20]=0;out[22]=out[23]=0;
        int sum=CheckSum.chkSum(out,20,n-20);out[22]=(byte)(sum>>>8);out[23]=(byte)sum;
        IPPacket original=new IPPacket(p,0,n);new IPPacket(out,0,n).updateHeader(64,1,original.getDestIP(),original.getSourceIP());
        return out;
    }
    public static int protocol(byte[] p,int n) { return n>=20 && n<=p.length && (p[0]>>>4 & 15)==4 ? p[9]&255 : -1; }
    public static boolean isTcpDns(byte[] p,int n) {
        if (protocol(p,n)!=6) return false;
        int header=(p[0]&15)*4;
        return header>=20 && header<=60 && n>=header+20 && DnsCodec.u16(p,2)==n && (DnsCodec.u16(p,6)&0x3fff)==0 &&
            (p[16]&255)==10 && (p[17]&255)==111 && p[18]==0 && p[19]==2 && DnsCodec.u16(p,header+2)==53;
    }
    /** Reject unsupported DNS TCP quickly during a handover instead of silently holding a SYN. */
    public static byte[] tcpReset(byte[] p,int n) {
        if (!isTcpDns(p,n)) return null;
        int header=(p[0]&15)*4,tcpHeader=((p[header+12]>>>4)&15)*4,flags=p[header+13]&255;
        if (tcpHeader<20 || header+tcpHeader>n || (flags&4)!=0) return null;
        byte[] out=new byte[40];IPPacket original=new IPPacket(p,0,n);
        IPPacket.createIPPacket(out,0,40,4,64,6,original.getDestIP(),original.getSourceIP());
        out[21]=53;out[22]=p[header];out[23]=p[header+1];out[32]=0x50;
        java.nio.ByteBuffer incoming=java.nio.ByteBuffer.wrap(p),response=java.nio.ByteBuffer.wrap(out);
        if ((flags&16)!=0) { response.putInt(24,incoming.getInt(header+8));out[33]=4; }
        else { response.putInt(28,incoming.getInt(header+4)+(n-header-tcpHeader)+((flags&2)!=0?1:0)+((flags&1)!=0?1:0));out[33]=20; }
        byte[] pseudo=new byte[32];System.arraycopy(out,12,pseudo,0,8);pseudo[9]=6;pseudo[11]=20;System.arraycopy(out,20,pseudo,12,20);
        int sum=CheckSum.chkSum(pseudo,0,32);out[36]=(byte)(sum>>>8);out[37]=(byte)sum;
        return out;
    }
    public static byte[] payload(UDPPacket q) { return Arrays.copyOfRange(q.getData(),28,q.getIPPacketLength()); }
    public static byte[] reply(UDPPacket q, byte[] dns) {
        byte[] out=new byte[28+dns.length];
        System.arraycopy(dns,0,out,28,dns.length);
        UDPPacket r=UDPPacket.createUDPPacket(out,0,out.length,4);
        r.updateHeader(64,17,q.getDestIP(),q.getSourceIP());
        r.updateHeader(53,q.getSourcePort());
        return out;
    }
}
