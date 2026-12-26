package io.github.fredericxs.neuralfour;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

public class ProfilesTest {
    static void check(boolean test) { if(!test) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        File dir=Files.createTempDirectory("nf-modes").toFile();
        Library db=new Library(dir);
        byte[] raw={1,2,3,4};
        String hash=Cab.sha(raw);
        ByteBuffer w=ByteBuffer.allocate(Nam.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        w.putFloat(0,.25f).putFloat(633*4,.5f).putFloat(Nam.BYTES-4,.01f);
        Nam n=new Nam(w.array(),"TONE");
        try {
            for(Library.Mode mode:Library.Mode.values()) {
                String key=mode.key(hash);
                check(db.fetch(key)==null);
                db.save(new Library.Entry(key,"input.nam",n,48000,.03,.98,mode));
                if(mode==Library.Mode.FAST) {
                    // 0.5.0 stored the unmodified input hash and no mode byte.
                    check(key.equals(hash));
                    File f=new File(db.dir,key+".compact");
                    check(f.length()==64+2+64+2+9+2+4+4+8+8+Nam.BYTES);
                }
                Converter c=new Converter(db,dir,mode,(s,p)->true);
                check(c.prepare(raw,"input.nam").mode==mode);
                check(c.prepare(db.fetch(key).export(),"direct.nam").esr==-1);
            }
            check(db.entries().size()==4);
            for(Library.Mode mode:Library.Mode.values()) check(db.fetch(mode.key(hash)).mode==mode);
            System.out.println("3 independent profiles, legacy layout and direct import OK");
        } finally {
            for(File f:db.dir.listFiles()) f.delete();
            db.dir.delete(); dir.delete();
        }
    }
}
