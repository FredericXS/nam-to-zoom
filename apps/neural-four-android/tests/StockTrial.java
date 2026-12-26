package io.github.fredericxs.neuralfour;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class StockTrial {
    public static void main(String[] args) throws Exception {
        File root=new File(args[0]);
        List<Stock.Item> items=Stock.catalog(new FileInputStream("stock.tsv"));
        String mode=args[2];
        if(mode.equals("archives")) {
            for(Stock.Item item:items) {
                try(InputStream in=new FileInputStream(new File(args[1],item.file.replace(".ZD2",".zip")))) {
                    item.unpack(root,in);
                }
                byte[] b=item.load(root); b[b.length/2]^=1;
                try { item.cache(root,b); throw new AssertionError("changed data accepted"); }
                catch(IOException expected) { item.load(root); }
            }
            return;
        }
        Trial port=new Trial();
        Stock.Job read=new Stock.Job(items);
        new Install(read,root).run(port,s->{});
        Stock s=read.result;
        if(mode.equals("map")) {
            Stock.Job map=new Stock.Job(s);
            Install job=new Install(map,root);
            job.run(port,x->{});
            if(job.started || job.backup!=null ||
               !map.result.references.get(0x01000010).equals(new TreeSet<>(Arrays.asList(42,59))))
                throw new AssertionError();
            return;
        }
        if(mode.equals("unknown")) {
            if(s.available.size()!=147) throw new AssertionError();
            return;
        }
        if(s.available.size()!=148) throw new AssertionError(s.available.size());
        for(Stock.Item it:items) if(Arrays.asList(args).subList(3,args.length).contains(it.file)) s.selected.add(it);
        if(s.selected.size()!=args.length-3) throw new AssertionError();
        boolean preview=mode.equals("preview");
        boolean ok=preview || Arrays.asList("add","remove","restore","mixed","upgrade","large").contains(mode);
        try {
            Stock.Job plan=new Stock.Job(s,preview);
            Install job=new Install(plan,root);
            job.run(port,x->{});
            if(!ok || plan.result==null || job.verified==preview || job.started==preview) throw new AssertionError(mode);
            for(Stock.Item it:s.selected) {
                it.load(root);
                if(!preview) it.verify(Files.readAllBytes(new File(job.backup,it.file).toPath()));
            }
        } catch(IOException e) {
            if(ok) throw e;
            System.err.println(mode+" • "+e.getMessage());
        }
    }
}
