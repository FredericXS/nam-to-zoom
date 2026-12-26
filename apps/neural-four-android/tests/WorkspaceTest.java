package io.github.fredericxs.neuralfour;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public class WorkspaceTest {
    static void check(boolean value) { if(!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        File tmp=new File(args[0]);
        Library lib=new Library(tmp);
        Library.Mode mode=Library.Mode.valueOf(args.length>3?args[3]:"FAST");
        String name=new File(args[1]).getName();
        byte[] raw=Files.readAllBytes(Paths.get(args[1]));
        if(args.length>=3 && args[2].equals("original")) {
            try {
                new Converter(lib,tmp,mode,(s,p)->p<4).prepare(raw,name);
                throw new AssertionError("Cancellation ignored");
            } catch(IOException ok) { check(ok.getMessage().contains("cancelada")); }
            check(lib.entries().isEmpty());
        }
        int[] last={-1};
        Converter converter=new Converter(lib,tmp,mode,(s,p)->{
            check(p>=last[0]);
            if(p!=last[0] && p%5==0) System.out.println(p+"% "+s);
            last[0]=p;
            return true;
        });
        Library.Entry entry=converter.prepare(raw,name);
        System.out.println(entry.profile()+" "+entry.metrics());
        check(entry.mode==(entry.esr<0?Library.Mode.FAST:mode));
        if(args.length>=3 && args[2].equals("original")) check(entry.esr>=0 && entry.esr<=.05 && entry.cor>=.95);
        check(lib.entries().size()==1 && last[0]==100);
        Library.Entry renamed=entry.rename("TEST");
        lib.save(renamed);
        Library.Entry again=new Converter(lib,tmp,mode,(s,p)->p==0||p==100).prepare(raw,name);
        check(again.nam.label.equals("TEST") && entry.nam.hash.equals(again.nam.hash));
        byte[] portable=again.export();
        Nam reimport=ImportNam.parse(portable,"TEST.nam");
        check(reimport.hash.equals(again.nam.hash));
        Files.write(tmp.toPath().resolve("out.nam"),portable);
        Files.write(tmp.toPath().resolve("weights.bin"),reimport.values());
        File cached=new File(lib.dir,entry.key+".compact");
        try(RandomAccessFile file=new RandomAccessFile(cached,"rw")) { file.setLength(80); }
        check(lib.entries().size()==0 && lib.remove(again));
        System.out.println("Workspace OK");
    }
}
