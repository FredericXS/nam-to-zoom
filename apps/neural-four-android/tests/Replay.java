package io.github.fredericxs.neuralfour;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Replay {
    static byte[] bytes(String s) {
        byte[] out=new byte[s.length()/2];
        for(int i=0;i<out.length;i++) out[i]=(byte)Integer.parseInt(s.substring(2*i,2*i+2),16);
        return out;
    }
    static void check(boolean ok) {if(!ok) throw new AssertionError();}
    static final class Trace implements Four.Link {
        final Iterator<String> lines;
        final String fault;
        final List<Four.Request> seen=new ArrayList<>();
        int first=0;
        Trace(List<String> input,String mode) {lines=input.iterator(); fault=mode;}
        public byte[] ask(Four.Request q) throws IOException {
            seen.add(q);
            if (fault.equals("crc") && first>0 && (q==Four.Request.CLOSE || q==Four.Request.END || q==Four.Request.OFF))
                return bytes("52006e600000");
            if (fault.equals("space") && q==Four.Request.OFF) return bytes("52006e600000");
            String[] row=lines.next().split(" ");
            check(Arrays.equals(bytes("f0"+row[0]+"f7"),q.wire()));
            byte[] b=bytes(row[1]);
            Four.Frames decoder=new Four.Frames();
            decoder.push(0x90); decoder.push(60); decoder.push(0xf0);
            for(byte v:b) { check(decoder.push(v)==null); decoder.push(0xf8); }
            byte[] raw=decoder.push(0xf7);
            check(Arrays.equals(raw,b) && q.matches(raw));
            if(q==Four.Request.ID && fault.equals("id")) raw[7]=12;
            if(q==Four.Request.ID && fault.equals("fw")) raw[12]=49;
            if(q==Four.Request.SPACE && fault.equals("space")) raw[15]^=1;
            if(q==Four.Request.STATUS && raw[4]==4 && fault.equals("crc")) {raw[10]^=1; first++;}
            return raw;
        }
    }
    public static void main(String[] args) throws Exception {
        List<String> trace=Files.readAllLines(Paths.get(args[0]));
        Trace t=new Trace(trace,"ok");
        Four.Result r=Four.read(t,s->{});
        check(!t.lines.hasNext());
        check(r.hash.equals(args[1]) && r.free==241310 && r.effects.size()==Integer.parseInt(args[2])
              && r.installed==Integer.parseInt(args[3]) && r.nam==Boolean.parseBoolean(args[4])
              && r.cab==Boolean.parseBoolean(args[5]));
        System.out.println("Verified "+r.effects.size()+" entries, "+t.seen.size()+" requests");
        for (String fault:new String[]{"id","fw","space","crc"}) {
            Trace bad=new Trace(trace,fault);
            try {Four.read(bad,s->{});throw new AssertionError("accepted "+fault);}
            catch(IOException expected) {
                if(fault.equals("id") || fault.equals("fw")) check(bad.seen.size()==1);
                else check(bad.seen.get(bad.seen.size()-1)==Four.Request.OFF);
                if(fault.equals("crc")) check(bad.seen.containsAll(Arrays.asList(Four.Request.CLOSE,Four.Request.END)));
            }
        }
    }
}
