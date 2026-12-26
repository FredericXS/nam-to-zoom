package io.github.fredericxs.neuralfour;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static io.github.fredericxs.neuralfour.Nam.Kind.*;

/** Local JNI conversion, persistence, repeat import and portable round trip. */
public class Drive328Test {
    static void check(boolean value) { if(!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        Path d=Files.createDirectory(Paths.get(args[0]));
        byte[] input=Files.readAllBytes(Paths.get(args[1]));
        Library lib=new Library(d.toFile());
        Library.Mode mode=Library.Mode.valueOf(args[2]);
        Library.Entry entry=new Converter(lib,d.toFile(),mode,(s,p)->true).prepare(input,"TEST.nam",LIGHT);
        check(entry.nam.kind==LIGHT && entry.nam.values().length==1312);
        check(entry.esr>=0 && entry.esr<=.05 && entry.cor>=.95);
        System.out.println(entry.metrics());
        Converter cached=new Converter(lib,d.toFile(),mode,(s,p)->p==0 || p==100);
        Library.Entry again=cached.prepare(input,"TEST.nam",LIGHT);
        check(entry.key.equals(again.key) && entry.nam.hash.equals(again.nam.hash));
        check(!entry.key.equals(mode.key(Cab.sha(input))));
        try { entry.categorize(AMP); throw new AssertionError(); } catch(IOException expected) {}
        byte[] portable=entry.rename("DRIVE").export();
        Library.Entry direct=cached.prepare(portable,"TEST.nam");
        check(direct.esr==-1 && direct.nam.hash.equals(entry.nam.hash) && direct.nam.kind==LIGHT);
        check(lib.entries().size()==2);
        Files.write(d.resolve("out.nam"),portable);
        Files.write(d.resolve("weights.bin"),direct.nam.values());
        System.out.println("DRIVE 328 training and cache OK");
    }
}
