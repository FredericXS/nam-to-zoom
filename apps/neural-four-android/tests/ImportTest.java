package io.github.fredericxs.neuralfour;
import java.io.*;
import java.nio.file.*;

public class ImportTest {
    public static void main(String[] args) throws Exception {
        for(String path:args) {
            File f=new File(path);
            boolean bad=f.getName().startsWith("bad");
            try {
                Nam n=ImportNam.parse(Files.readAllBytes(f.toPath()),f.getName());
                if(bad) throw new AssertionError("Invalid model accepted");
                System.out.println(n.label+" "+n.hash);
            } catch(IOException e) {
                if(!bad) throw e;
                System.out.println("Rejected "+f.getName());
            }
        }
    }
}
