package io.github.fredericxs.neuralfour;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Trial implements Install.Port {
    private final DataInputStream in=new DataInputStream(System.in);
    private final DataOutputStream out=new DataOutputStream(System.out);
    private byte[] send(byte[] b) throws IOException {
        out.writeInt(b.length);
        out.write(b);
        out.flush();
        int n=in.readInt();
        if(n<0) throw new IOException("Desconectado");
        byte[] r=new byte[n]; in.readFully(r); return r;
    }
    public byte[] ask(Four.Request q) throws IOException {
        byte[] b=send(q.wire());
        if(!q.matches(b)) throw new AssertionError(q);
        return b;
    }
    public byte[] send(Install.Frame frame) throws IOException { return send(frame.wire()); }
    private static void manage(Path dir,String mode) throws Exception {
        Trial port=new Trial();
        Rack.Job scan=new Rack.Job();
        boolean ok=mode.equals("preview") || mode.equals("remove") || mode.equals("restore") || mode.equals("mixed") || mode.equals("add");
        try {
            new Install(scan,dir.toFile()).run(port,s->{});
            Rack list=scan.result;
            if(mode.equals("restore")) {
                for(Rack.Item item:list.copies) if(item.t==Install.Target.A2 || item.weights==null) list.select(item);
                if(list.changes.size()!=3) throw new AssertionError(list.changes.size());
            } else if(mode.equals("add") || mode.equals("occupied")) {
                list.add(new Nam(Files.readAllBytes(dir.resolve("weights.bin")),"TEST"));
            } else {
                if(mode.equals("mixed")) {
                    list.select(list.installed.get(Install.Target.CAB));
                    byte[] weights=Files.readAllBytes(dir.resolve("weights.bin")); weights[0]^=1;
                    list.add(new Nam(weights,"NEXT"));
                } else for(Rack.Item item:list.installed.values()) list.select(item);
            }
            Rack.Job action=new Rack.Job(list,mode.equals("preview"));
            Install job=new Install(action,dir.toFile());
            job.run(port,s->{});
            if(mode.equals("preview")) {
                if(job.started || action.result!=list || job.backup!=null) throw new AssertionError(mode);
                return;
            }
            if(!ok || !job.verified || action.result==null || job.backup==null) throw new AssertionError(mode);
            for(Install.Target t:list.changes.keySet()) {
                if(!new File(job.backup,t.file).isFile()) throw new AssertionError(t);
            }
        } catch(IOException e) {
            if(ok) throw e;
            System.err.println(mode+" • "+e.getMessage());
        }
    }
    public static void main(String[] args) throws Exception {
        Path dir=Paths.get(args[0]);
        if(args[1].equals("manager")) { manage(dir,args[2]); return; }
        byte[] template=Files.readAllBytes(dir.resolve("cab.bin"));
        if(!Discovery.candidate(0x1686,"") || !Discovery.candidate(-1,"ZOOM G Series")
           || Discovery.candidate(-1,"Generic MIDI")) throw new AssertionError();
        if(args[1].equals("convert")) {
            for(File f:dir.toFile().listFiles()) {
                if(!f.getName().endsWith(".wav")) continue;
                boolean invalid=f.getName().startsWith("bad");
                try {
                    Cab c=new Cab(Files.readAllBytes(f.toPath()),template);
                    if(invalid) throw new AssertionError(f);
                    Files.write(dir.resolve(f.getName()+".bin"),c.data());
                } catch(IOException e) { if(!invalid) throw e; }
            }
            return;
        }
        Cab c=new Cab(Files.readAllBytes(dir.resolve("test.wav")),template);
        boolean lite=args.length>3;
        if(lite) {
            byte[] base=Files.readAllBytes(dir.resolve("installed.bin"));
            byte[] small=Files.readAllBytes(dir.resolve("lite.bin"));
            c=new Cab(base,template,small);
            Files.write(dir.resolve("prepared.bin"),c.data());
            base[111]^=1;
            try { new Cab(base,template,small); throw new AssertionError("accepted altered cabinet"); }
            catch(IOException expected) {}
        }
        boolean amp=args.length>4;
        Install job=amp?new Install(new Nam(Files.readAllBytes(dir.resolve("weights.bin")),"TEST"),
                Integer.parseInt(args[4]),args[2],dir.toFile()):new Install(c,args[2],dir.toFile());
        try {
            Four.Result r=job.run(new Trial(),s->{});
            if(!args[1].equals("ok") || !r.nam || !r.cab || r.lite!=lite || !job.verified)
                throw new AssertionError();
        } catch(IOException e) {
            if(args[1].equals("ok")) throw e;
        }
    }
}
