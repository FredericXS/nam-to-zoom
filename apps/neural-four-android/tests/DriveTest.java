package io.github.fredericxs.neuralfour;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.json.JSONObject;
import static io.github.fredericxs.neuralfour.Nam.Kind.*;

public class DriveTest {
    static void check(boolean value) { if(!value) throw new AssertionError(); }
    static void library(Path d,byte[] raw) throws Exception {
        Library lib=new Library(d.toFile());
        Converter c=new Converter(lib,d.toFile(),(s,p)->true);
        JSONObject json=new JSONObject(new String(raw,"UTF-8"));
        json.put("metadata",new JSONObject().put("gear_type","pedal").put("pedal_type","overdrive"));
        byte[] src=json.toString().getBytes("UTF-8");
        Library.Entry first=c.prepare(src,"test.nam");
        check(first.nam.kind==DRIVE);
        Library.Entry changed=c.prepare(src,"test.nam",AMP);
        check(changed.nam.kind==AMP && changed.nam.hash.equals(first.nam.hash));
        check(c.prepare(src,"test.nam").nam.kind==AMP && lib.entries().size()==1);
        Library.Entry named=changed.categorize(DRIVE).rename("PEDAL"); lib.save(named);
        check(lib.fetch(named.key).nam.kind==DRIVE);
        Library.Entry reimport=c.prepare(named.export(),"PEDAL.nam");
        check(reimport.nam.kind==DRIVE && reimport.nam.hash.equals(first.nam.hash));
        for(Library.Mode m:Library.Mode.values()) {
            Library.Entry old=new Library.Entry(m.key(first.key),"old",changed.nam,48000,.01,.999,m);
            lib.save(old);
            check(lib.fetch(old.key).nam.kind==AMP && lib.fetch(old.key).mode==m);
            lib.save(old.categorize(DRIVE));
            check(lib.fetch(old.key).nam.kind==DRIVE && lib.fetch(old.key).mode==m);
        }
        json.put("metadata",new JSONObject().put("gear_type","pedal").put("tone_type","distortion"));
        check(c.prepare(json.toString().getBytes("UTF-8"),"fx.nam").nam.kind==DRIVE);
        json.put("metadata",new JSONObject().put("gear_type","amp").put("pedal_type","fuzz"));
        check(c.prepare(json.toString().getBytes("UTF-8"),"drive.nam").nam.kind==AMP);
    }
    public static void main(String[] args) throws Exception {
        Path d=Paths.get(args[0]);
        byte[] raw=Files.readAllBytes(Paths.get(args[1]));
        Nam source=ImportNam.parse(raw,"PEDAL.nam");
        boolean light=source.kind==LIGHT;
        Nam.Kind kind=light?LIGHT:DRIVE;
        Install.Target first=light?Install.Target.L1:Install.Target.D1;
        if(light) try(InputStream in=new FileInputStream("../../release/g1x-drive328.bin")) { Nam.loadLight(in); }
        Nam drive=new Nam(source.values(),"PEDAL",kind);
        String mode=args[2];
        if(mode.equals("next")) { byte[] w=drive.values(); w[0]^=1; drive=new Nam(w,"PEDAL",kind); }
        if(mode.equals("library")) { library(d,raw); return; }
        Trial port=new Trial();
        boolean fail=Arrays.asList("occupied","storage","damaged","patch","duplicateAmp","wrongGroup").contains(mode);
        try {
            Rack.Job query=new Rack.Job();
            new Install(query,d.toFile()).run(port,s->{});
            Rack rack=query.result;
            if(mode.equals("remove") || mode.equals("patch") || mode.equals("damaged")) {
                rack.select(rack.installed.get(first));
            } else if(mode.equals("restore")) {
                for(Rack.Item item:rack.copies) if(item.t==first) rack.select(item);
            } else if(mode.equals("mixed") || mode.equals("full")) {
                int n=mode.equals("full")?4:1;
                for(int i=0;i<n;i++) {
                    byte[] w=drive.values(); w[0]^=i;
                    rack.add(new Nam(w,"PEDAL",kind));
                    if(light) w=ImportNam.parse(Files.readAllBytes(Paths.get(args[3])),"TEST.nam").values();
                    w[0]^=(byte)(8+i*8);
                    rack.add(new Nam(w,"TEST",AMP));
                }
            } else {
                Nam pick=mode.equals("duplicateAmp")?source:drive;
                int slot=Install.available(rack.info,pick.kind);
                check(slot==((mode.equals("next") || (light && mode.equals("duplicateAmp")))?2:pick.kind.first));
                Install install=new Install(pick,slot,rack.info.hash,d.toFile());
                install.run(port,s->{});
                check(install.verified && !fail);
                return;
            }
            Rack.Job action=new Rack.Job(rack);
            Install install=new Install(action,d.toFile());
            install.run(port,s->{});
            check(install.verified && !fail);
            if(mode.equals("full")) for(Nam.Kind k:new Nam.Kind[]{AMP,kind})
                check(Install.available(action.result.info,k)==0);
        } catch(IOException e) {
            if(!fail) throw e;
            System.err.println(mode+" • "+e.getMessage());
        }
    }
}
