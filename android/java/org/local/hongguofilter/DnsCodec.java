// SPDX-License-Identifier: GPL-2.0-or-later
package org.local.hongguofilter;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Bounded DNS question parser. No URLs, remote lists, or query logging. */
public final class DnsCodec {
    private final Set<String> rules = new HashSet<>();
    public DnsCodec(InputStream input) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.US_ASCII))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim().toLowerCase(Locale.ROOT);
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (!line.matches("[a-z0-9-]+(\\.[a-z0-9-]+)+") || line.length() > 253) throw new IOException("Invalid rule");
                rules.add(line);
            }
        }
        if (rules.size() != 4) throw new IOException("Unexpected rule count");
    }
    static int u16(byte[] b, int p) { return ((b[p] & 255) << 8) | (b[p+1] & 255); }
    public static final class Question {
        public final String host;
        public final int end;
        Question(String h, int e) { host=h; end=e; }
    }
    public static Question parse(byte[] b) throws IOException {
        if (b.length < 17 || b.length > 65507 || (b[2] & 0xf8) != 0 || u16(b,4) != 1 || u16(b,6) != 0 || u16(b,8) != 0)
            throw new IOException("Unsupported DNS query");
        int p=12, wire=0;
        StringBuilder name = new StringBuilder();
        while (true) {
            if (p >= b.length) throw new IOException("Truncated name");
            int len=b[p++] & 255;
            if (len==0) break;
            // Compressed question names are deliberately rejected, never followed recursively.
            if (len>63 || p+len>b.length || (wire+=len+1)>254) throw new IOException("Invalid name");
            if (name.length()>0) name.append('.');
            for (int i=0;i<len;i++) {
                int c=b[p++] & 255;
                if (!(c>='a'&&c<='z' || c>='A'&&c<='Z' || c>='0'&&c<='9' || c=='-' || c=='_'))
                    throw new IOException("Unsupported label");
                name.append((char)c);
            }
        }
        if (name.length()==0 || p+4>b.length || u16(b,p+2)!=1) throw new IOException("Invalid question");
        return new Question(name.toString().toLowerCase(Locale.ROOT),p+4);
    }
    public boolean blocked(String host) {
        host=host.toLowerCase(Locale.ROOT);
        for (String rule:rules) if (host.equals(rule) || host.endsWith("."+rule)) return true;
        return false;
    }
    public static byte[] error(byte[] query, Question q, int code) {
        byte[] out=Arrays.copyOf(query,q.end);
        out[2]=(byte)(0x80 | (query[2]&1)); // QR, preserve recursion-desired only.
        out[3]=(byte)(0x80 | code);
        Arrays.fill(out,6,12,(byte)0);
        return out;
    }
    public static boolean validResponse(byte[] query, byte[] response) {
        if (response.length<12 || response[0]!=query[0] || response[1]!=query[1] || (response[2]&0x80)==0 || u16(response,4)!=1) return false;
        // Match the complete question, case-insensitively; reject malformed/compressed questions.
        try {
            byte[] copy=response.clone(); copy[2]=query[2]; copy[3]=query[3]; copy[6]=copy[7]=copy[8]=copy[9]=0;
            Question a=parse(query), b=parse(copy);
            return a.host.equals(b.host) && u16(query,a.end-4)==u16(response,b.end-4);
        } catch (IOException ex) { return false; }
    }
}
