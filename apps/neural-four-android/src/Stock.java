package io.github.fredericxs.neuralfour;

import java.io.*;
import java.net.URL;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.net.ssl.HttpsURLConnection;
import static io.github.fredericxs.neuralfour.Four.*;
import static io.github.fredericxs.neuralfour.Four.Request.*;
import static io.github.fredericxs.neuralfour.Install.*;

/** Original G1X FOUR effects only. No filenames or URLs supplied over USB or by the network. */
final class Stock {
    static final class Item {
        final String file,version,hash,title;
        final int id,length;
        private Item(String line) throws IOException {
            String[] fields=line.split("\\t");
            ensure(fields.length==6,"Metadados Zoom incompletos");
            id=Integer.parseInt(fields[0],16);
            file=fields[1]; version=fields[2]; length=Integer.parseInt(fields[3]);
            hash=fields[4]; title=fields[5];
            ensure(id>0 && file.matches("[A-Z0-9_-]{1,8}[.]ZD2") && !file.startsWith("N2Z")
                    && version.matches("[0-9][.][0-9]{2}") && length>144 && length<=65536
                    && hash.matches("[0-9a-f]{64}"),"Referência Zoom inválida");
        }
        int pages() { return (length+4089)/4090*4090; }
        String group() {
            return new String[]{"","Dinâmica","Filtro","Drive","Amp","Cabinet","Modulação",
                "SFX","Delay","Reverb","","Pedal"}[id>>>24];
        }
        void verify(byte[] d) throws IOException {
            ensure(d.length==length && hash.equals(Cab.sha(d)),"Arquivo diferente do original Zoom • "+file);
            ByteBuffer b=ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
            CRC32 crc=new CRC32(); crc.update(d,12,d.length-28);
            ensure(prefix(d,90,68,76,70) && (d[12]&2)!=0 && b.getInt(96)==id &&
                   version.equals(new String(d,89,4,StandardCharsets.US_ASCII)) &&
                   b.getInt(8)==(int)(crc.getValue()^0xffffffffL),"Identidade Zoom inválida • "+file);
        }
        byte[] read(Port p) throws IOException {
            Frame open=Frame.original(this,2);
            try {
                p.send(open); p.send(open);
                byte[] d=readBlocks(p,length);
                verify(d); return d;
            } finally { Install.close(p); }
        }
        File local(File root) { return new File(new File(root,"zoom-originals"),hash); }
        byte[] load(File root) throws IOException {
            File f=local(root);
            ensure(f.length()==length,"Baixe primeiro • "+title);
            byte[] d=Files.readAllBytes(f.toPath()); verify(d); return d;
        }
        void cache(File root,byte[] d) throws IOException {
            verify(d);
            File f=local(root);
            Files.createDirectories(f.getParentFile().toPath());
            File tmp=File.createTempFile("zoom-",".tmp",f.getParentFile());
            try {
                save(tmp.getParentFile(),tmp.getName(),d);
                Files.move(tmp.toPath(),f.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
                load(root);
            } finally { tmp.delete(); }
        }
        void unpack(File root,InputStream input) throws IOException {
            byte[] data;
            try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(Cab.bytes(input,131072)))) {
                ZipEntry entry=zip.getNextEntry();
                ensure(entry!=null && file.equals(entry.getName()),"Pacote Zoom inesperado • "+title);
                data=Cab.bytes(zip,length);
                ensure(zip.getNextEntry()==null,"Pacote Zoom com arquivos extras");
            }
            cache(root,data);
        }
        void download(File root) throws IOException {
            String url="https://www.zoom.co.jp/archive/ZDLM/ZDLF3/"+file.replace(".ZD2",".zip");
            HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();
            try {
                c.setInstanceFollowRedirects(false); c.setUseCaches(false);
                c.setConnectTimeout(12000); c.setReadTimeout(20000);
                ensure(c.getResponseCode()==200,"Download indisponível • "+title);
                try(InputStream input=c.getInputStream()) { unpack(root,input); }
            } finally { c.disconnect(); }
        }
    }

    static List<Item> catalog(InputStream in) throws IOException {
        List<Item> items=new ArrayList<>();
        Set<Integer> ids=new HashSet<>(); Set<String> names=new HashSet<>();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))) {
            for(String line;(line=r.readLine())!=null;) {
                Item item=new Item(line);
                ensure(ids.add(item.id) && names.add(item.file),"Original duplicado");
                items.add(item);
            }
        }
        ensure(items.size()==148,"Catálogo de referência incompleto");
        return Collections.unmodifiableList(items);
    }

    final List<Item> items;
    private final byte[] index;
    final Result info;
    Map<Integer,Set<Integer>> references;
    final Map<Item,Effect> available=new LinkedHashMap<>();
    final Set<Item> cached=new HashSet<>(), selected=new LinkedHashSet<>();
    private Stock(List<Item> items,byte[] data,int free,File root) throws IOException {
        this.items=items; index=data.clone(); info=parse(index); info.free=free;
        for(Item t:items) {
            for(Effect e:info.effects) if(t.id==e.id && t.file.equals(e.name)) {
                if(t.version.equals(e.version) || (!e.installed && t.id==0x06000110 &&
                   e.version.equals("1.40") && t.version.equals("1.50"))) available.put(t,e);
            }
            if(t.local(root).isFile()) {
                try { t.load(root); cached.add(t); }
                catch(IOException ignored) { /* A broken cache is never installable. */ }
            }
        }
        ensure(!available.isEmpty(),"Nenhum efeito original compatível");
    }
    boolean installed(Item t) { return available.get(t).installed; }
    String version(Item t) {
        Effect e=available.get(t);
        return e==null || t.version.equals(e.version)?t.version:e.version+" → "+t.version;
    }
    List<Item> downloads() {
        List<Item> missing=new ArrayList<>();
        for(Item t:selected) if(!installed(t) && !cached.contains(t)) missing.add(t);
        return missing;
    }
    int minimum() {
        int n=16360;
        for(Item t:selected) if(!installed(t)) n+=t.pages();
        return n;
    }
    int projected() {
        int n=info.free;
        for(Item t:selected) n+=installed(t)?t.pages():-t.pages();
        return n;
    }
    String summary() {
        StringBuilder s=new StringBuilder();
        for(Item t:selected) s.append(installed(t)?"− Remover ":"+ Instalar ").append(t.title)
            .append("  ").append(version(t)).append("\n");
        return s+"Livre após o lote ≈ "+projected()+" bytes";
    }
    private byte[] revised(Set<Item> edits) throws IOException {
        byte[] next=index.clone();
        int count=info.installed;
        for(Item t:edits) {
            ensure(available.containsKey(t),"Efeito fora da lista permitida");
            int pos=-1;
            for(int i=78;i<=SIZE-26;i+=26) {
                if(index[i]==0 || index[i]=='<' || index[i]=='>') continue;
                if(ByteBuffer.wrap(index).order(ByteOrder.LITTLE_ENDIAN).getInt(i+19)!=t.id) continue;
                ensure(pos<0 && new String(index,i,12,StandardCharsets.US_ASCII).trim().equals(t.file),"Registro ambíguo");
                pos=i;
            }
            ensure(pos>=0 && index[pos+18]==(installed(t)?1:0),"Registro original divergente");
            next[pos+18]=(byte)(installed(t)?0:1);
            if(!installed(t)) System.arraycopy(t.version.getBytes(StandardCharsets.US_ASCII),0,next,pos+13,4);
            count+=installed(t)?-1:1;
        }
        Result after=parse(next);
        ensure(after.installed==count && after.effects.size()==info.effects.size(),"Catálogo previsto inválido");
        return next;
    }

    static final class Job {
        private final List<Item> items;
        private final Stock before;
        private final Set<Item> edits=new LinkedHashSet<>();
        final Map<Integer,String> removing=new LinkedHashMap<>();
        final String description;
        final boolean preview;
        final boolean map;
        Stock result;
        Job(List<Item> items) {
            this.items=items; before=null; preview=false; map=false; description="Lendo originais Zoom";
        }
        Job(Stock stock) throws IOException {
            before=stock; items=stock.items; preview=true; map=true;
            ensure(stock.selected.isEmpty(),"Limpe a seleção antes de mapear");
            description="Mapeando os 50 patches salvos • somente leitura";
        }
        Job(Stock stock,boolean preview) throws IOException {
            before=stock; items=stock.items; this.preview=preview; map=false;
            edits.addAll(stock.selected);
            ensure(!edits.isEmpty(),"Selecione efeitos");
            stock.revised(edits);
            for(Item t:edits) if(stock.installed(t)) removing.put(t.id,t.title);
            ensure(preview || stock.info.free>=stock.minimum(),"Espaço inicial insuficiente. Aplique as remoções primeiro.");
            ensure(preview || stock.downloads().isEmpty(),"Baixe os originais selecionados");
            description=preview?"Teste sem gravação na Zoom":stock.summary();
        }
        boolean query() { return before==null || preview; }
        private Stock read(Port p,File root) throws IOException {
            byte[] old=readIndex(p);
            ensure(Arrays.equals(old,readIndex(p)),"As leituras do catálogo divergiram");
            return new Stock(items,old,space(p.ask(SPACE)),root);
        }
        Result run(Install session,Port p,File root,Progress log) throws IOException {
            log.note("Conferindo originais da G1X FOUR");
            Stock fresh=read(p,root);
            if(before==null) { result=fresh; return fresh.info; }
            ensure(Arrays.equals(before.index,fresh.index),"Catálogo alterado. Atualize a leitura.");
            if(map) {
                fresh.references=PatchUse.scan(p,Collections.emptyMap(),log);
                ensure(Arrays.equals(fresh.index,readIndex(p)),"Catálogo alterado durante a leitura");
                result=fresh;
                return fresh.info;
            }
            byte[] next=fresh.revised(edits);
            fresh.selected.addAll(edits);
            ensure(preview || fresh.info.free>=fresh.minimum(),"Espaço livre insuficiente");
            PatchUse.checkIds(p,removing,log);
            long absent=status(p,CHECK_REF,log);
            ensure(absent==0xfffffffaL && status(p,CHECK_CAT,log)==0,"Presença inconclusiva. Nenhum arquivo será alterado.");
            Map<Item,byte[]> files=new LinkedHashMap<>();
            for(Item t:edits) {
                boolean remove=fresh.installed(t);
                ensure(status(p,t,log)==(remove?0:absent),"Arquivo divergente ou ocupado • "+t.file);
                if(remove) {
                    log.note("Copiando e verificando "+t.title);
                    byte[] d=t.read(p); t.cache(root,d); fresh.cached.add(t);
                }
                files.put(t,t.load(root));
            }
            ensure(Arrays.equals(fresh.index,readIndex(p)),"Catálogo alterado durante a conferência");
            if(preview) { result=fresh; return fresh.info; }

            File backup=Files.createTempDirectory(root.toPath(),"ZOOM-").toFile();
            save(backup,Target.INDEX.file,fresh.index); save(backup,"previsto.bin",next);
            for(Item t:edits) save(backup,t.file,files.get(t));
            session.backup=backup;
            log.note("Cópia interna • "+backup.getName());
            ensure(space(p.ask(SPACE))>=fresh.minimum(),"Memória insuficiente");
            for(Item t:edits) if(!fresh.installed(t)) {
                ensure(status(p,CHECK_CAT,log)==0 && status(p,t,log)==absent,"Destino ocupado • "+t.file);
                log.note("Instalando "+t.title+" • mantenha o USB conectado");
                session.started=true;
                writeOriginal(p,t,files.get(t));
                t.read(p);
            }
            for(Item t:edits) if(fresh.installed(t)) t.read(p);
            ensure(Arrays.equals(fresh.index,readIndex(p)) && space(p.ask(SPACE))>=16360,"Índice ou espaço alterado");
            log.note("Atualizando catálogo • não desconecte");
            session.commitIndex(p,log,next);
            for(Item t:edits) if(!fresh.installed(t)) t.read(p);
            for(Item t:edits) if(fresh.installed(t)) {
                ensure(Arrays.equals(next,readIndex(p)),"Catálogo mudou antes da remoção");
                t.verify(Files.readAllBytes(new File(backup,t.file).toPath()));
                t.read(p);
                log.note("Removendo "+t.title);
                try { p.send(Frame.original(t,3)); } finally { Install.close(p); }
                ensure(status(p,t,log)==absent && status(p,CHECK_CAT,log)==0,"Remoção não confirmada");
            }
            result=read(p,root);
            ensure(Arrays.equals(next,result.index),"Catálogo final divergente");
            session.verified=true;
            return result.info;
        }
    }
}
