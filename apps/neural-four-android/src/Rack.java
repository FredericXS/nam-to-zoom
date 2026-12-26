package io.github.fredericxs.neuralfour;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import static io.github.fredericxs.neuralfour.Four.*;
import static io.github.fredericxs.neuralfour.Four.Request.*;
import static io.github.fredericxs.neuralfour.Install.*;

/** The only editable slots are the six independent, verifiable Neural Four modules. */
final class Rack {
    static final class Item {
        final Target t;
        final String title,hash,weights;
        private final byte[] bytes;
        Item(Target t,byte[] raw,byte[] vx) throws IOException {
            ensure(t!=Target.INDEX && raw.length==t.length,"Módulo inválido");
            this.t=t; bytes=raw.clone(); hash=Cab.sha(bytes);
            if(t==Target.CAB || t==Target.LITE) {
                Cab.verify(bytes,t==Target.LITE);
                title=t==Target.LITE?"IR Lite":"IR CAB"; weights=null;
            } else {
                int slot=t.ordinal()-Target.A2.ordinal()+2;
                String name=new String(bytes,100,11,StandardCharsets.US_ASCII).trim();
                ensure(name.startsWith("N"+slot+" "),"Identificação do AMP divergente");
                Nam n=new Nam(Arrays.copyOfRange(bytes,Nam.OFFSET,Nam.OFFSET+Nam.BYTES),name.substring(3));
                ensure(Arrays.equals(bytes,n.build(vx,slot,t.id)),"AMP diferente do modelo verificado");
                weights=n.hash; title=name;
            }
        }
        int pages() { return ((t.length+4089)/4090)*4090; }
    }
    final Result info;
    private final byte[] index,vx;
    final Map<Target,Item> installed=new EnumMap<>(Target.class);
    final List<Item> copies=new ArrayList<>();
    final Set<Target> conflicts=EnumSet.noneOf(Target.class);
    final Map<Target,Item> changes=new EnumMap<>(Target.class);

    private Rack(byte[] raw,byte[] vx,int free) throws IOException {
        this.index=raw.clone(); info=parse(index); info.free=free;
        ensure(info.nam && Nam.VX.equals(Cab.sha(vx)),"O VXTB3 de referência precisa estar instalado");
        this.vx=vx.clone();
    }
    static Rack read(Port p,Progress log) throws IOException {
        byte[] old=readIndex(p);
        ensure(Arrays.equals(old,readIndex(p)),"As leituras do catálogo divergiram");
        ensure(parse(old).nam,"O gerenciador exige o VXTB3 instalado");
        Rack rack=new Rack(old,readFile(p,READ_NAM,Nam.LENGTH),space(p.ask(SPACE)));
        for(Target t:Target.values()) if(t!=Target.INDEX) {
            for(Effect e:rack.info.effects) {
                if(e.id!=t.id && !e.name.equalsIgnoreCase(t.file)) continue;
                if(e.id!=t.id || !e.name.equals(t.file) || !e.installed || !"0.01".equals(e.version)) {
                    rack.conflicts.add(t); continue;
                }
                log.note("Conferindo "+t.file);
                rack.installed.put(t,new Item(t,readFile(p,t.read,t.length),rack.vx));
            }
        }
        return rack;
    }
    void loadCopies(File root) {
        File[] dirs=root.listFiles((d,n)->n.startsWith("IR-") || n.startsWith("NAM-") || n.startsWith("FX-"));
        if(dirs==null) return;
        Arrays.sort(dirs,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
        Set<String> seen=new HashSet<>();
        for(File dir:dirs) for(Target t:Target.values()) {
            if(t==Target.INDEX || installed.containsKey(t) || conflicts.contains(t)) continue;
            File f=new File(dir,t.file);
            if(!f.isFile() || f.length()!=t.length) continue;
            try {
                Item item=new Item(t,Files.readAllBytes(f.toPath()),vx);
                if(seen.add(item.hash)) copies.add(item);
            } catch(IOException ignored) { /* Never offer an unverified backup. */ }
        }
    }
    Item cabinet(Cab c) throws IOException {
        return new Item(c.lite()?Target.LITE:Target.CAB,c.data(),vx);
    }
    void add(Nam nam) throws IOException {
        for(Target t:Target.values()) if(t!=Target.INDEX && t.id>>>24==4 && !installed.containsKey(t)
                && !conflicts.contains(t) && !changes.containsKey(t)) {
            int slot=t.ordinal()-Target.A2.ordinal()+2;
            select(new Item(t,nam.build(vx,slot,t.id),vx)); return;
        }
        throw new IOException("Sem posição AMP livre. Aplique as remoções antes de reutilizar a posição.");
    }
    void select(Item it) throws IOException {
        Target t=it.t;
        ensure(!conflicts.contains(t) && !changes.containsKey(t),"Posição já selecionada ou protegida");
        if(installed.containsKey(t)) ensure(installed.get(t)==it,"Não é permitido substituir um efeito");
        else if(it.weights!=null) {
            for(Item old:installed.values()) ensure(!it.weights.equals(old.weights),"Captura já instalada em "+old.title);
            for(Item other:changes.values()) ensure(!it.weights.equals(other.weights),"Captura já selecionada");
        }
        changes.put(t,it);
    }
    int delta() {
        int delta=0;
        for(Item it:changes.values()) delta+=installed.containsKey(it.t)?it.pages():-it.pages();
        return delta;
    }
    int minimum() {
        int total=16360;
        for(Item it:changes.values()) if(!installed.containsKey(it.t)) total+=it.pages();
        return total;
    }
    String summary() {
        StringBuilder s=new StringBuilder();
        for(Item it:changes.values()) s.append(installed.containsKey(it.t)?"Remover  ":"Instalar  ")
            .append(it.title).append("  •  ").append(it.hash.substring(0,8)).append("\n");
        return s+"Livre após aplicar ≈ "+(info.free+delta())+" bytes";
    }
    private static byte[] row(Target t) {
        byte[] b=new byte[26];
        System.arraycopy(t.file.getBytes(StandardCharsets.US_ASCII),0,b,0,10);
        System.arraycopy("0.01".getBytes(StandardCharsets.US_ASCII),0,b,13,4);
        b[18]=1; ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).putInt(19,t.id);
        return b;
    }
    private byte[] revised(Map<Target,Item> edits) throws IOException {
        byte[] next=index.clone();
        int count=info.installed;
        // Work on a clone. The original order and every unrelated byte are preserved.
        for(boolean remove:new boolean[]{true,false}) for(Target t:edits.keySet()) {
            if(remove!=installed.containsKey(t)) continue;
            ensure(t!=Target.INDEX && !conflicts.contains(t),"Posição protegida");
            int pos=-1; byte[] record=row(t);
            for(int i=78;i<=SIZE-52;i+=26) {
                boolean found=remove?Arrays.equals(record,Arrays.copyOfRange(next,i,i+26)):
                    next[i]==60 && next[i+1]==60 && next[i+2]==60 && next[i+3]==0 && next[i+4]==(t.id>>>24);
                if(found) { ensure(pos<0,"Registro ambíguo"); pos=i; }
            }
            ensure(pos>=0,"Registro inesperado. Catálogo preservado.");
            if(remove) {
                System.arraycopy(next,pos+26,next,pos,SIZE-pos-26);
                Arrays.fill(next,SIZE-26,SIZE,(byte)0);
                count--;
            } else {
                for(int i=SIZE-26;i<SIZE;i++) ensure(next[i]==0,"Catálogo sem espaço");
                System.arraycopy(next,pos,next,pos+26,SIZE-pos-26);
                System.arraycopy(record,0,next,pos,26); count++;
            }
        }
        Result after=parse(next);
        ensure(after.nam && after.installed==count && after.effects.size()==info.effects.size()+count-info.installed,
               "Alteração de catálogo inválida");
        return next;
    }

    static final class Job {
        final Rack before;
        final Map<Target,Item> edits=new EnumMap<>(Target.class);
        final Set<Target> removing=EnumSet.noneOf(Target.class);
        final String description;
        Rack result;
        final boolean preview;
        Job() { preview=false; before=null; description="Lendo efeitos personalizados"; }
        Job(Rack rack) throws IOException { this(rack,false); }
        Job(Rack rack,boolean preview) throws IOException {
            this.preview=preview;
            before=rack;
            ensure(!rack.changes.isEmpty() && (preview || rack.info.free>=rack.minimum()),"Margem de memória insuficiente");
            edits.putAll(rack.changes);
            for(Target t:edits.keySet()) if(rack.installed.containsKey(t)) removing.add(t);
            rack.revised(edits);
            description=preview?"Conferir uso nos patches • somente leitura":rack.summary();
        }
        boolean query() { return before==null || preview; }
        private void checkFiles(Port p,Map<Target,Item> items) throws IOException {
            ensure(Nam.VX.equals(Cab.sha(readFile(p,READ_NAM,Nam.LENGTH))),"VXTB3 alterado");
            for(Item it:items.values()) ensure(Arrays.equals(it.bytes,readFile(p,it.t.read,it.t.length)),
                "Arquivo alterado • "+it.t.file);
        }
        Result run(Install session,Port p,File root,Progress log) throws IOException {
            log.note("Conferindo catálogo, VXTB3 e módulos personalizados");
            Rack fresh=read(p,log);
            if(before==null) { result=fresh; fresh.loadCopies(root); return fresh.info; }
            ensure(Arrays.equals(before.index,fresh.index),"O catálogo mudou. Atualize a leitura.");
            for(Item it:before.installed.values())
                ensure(fresh.installed.containsKey(it.t) && fresh.installed.get(it.t).hash.equals(it.hash),
                       "O efeito mudou. Atualize a leitura.");
            if(preview) {
                ensure(!removing.isEmpty(),"Selecione o efeito para verificar");
                PatchUse.check(p,removing,log);
                result=before;
                result.info.free=fresh.info.free;
                return result.info;
            }
            Map<Target,Item> after=new EnumMap<>(Target.class); after.putAll(fresh.installed);
            int needed=16360;
            for(Item it:edits.values()) {
                new Item(it.t,it.bytes,fresh.vx);
                if(removing.contains(it.t)) {
                    ensure(it.hash.equals(after.get(it.t).hash),"Remoção divergente");
                    after.remove(it.t);
                } else {
                    fresh.select(it);
                    after.put(it.t,it);
                    needed+=it.pages();
                }
            }
            ensure(fresh.info.free>=needed,"Memória insuficiente antes de aplicar");
            byte[] next=fresh.revised(edits);
            PatchUse.check(p,removing,log);
            long missing=status(p,CHECK_REF,log);
            ensure(missing!=0 && status(p,CHECK_CAT,log)==0,"Presença inconclusiva");
            for(Target t:edits.keySet()) {
                if(removing.contains(t)) ensure(status(p,t.check,log)==0,"Efeito ausente");
                else ensure(checkVacant(p,t,log)==missing,"Presença inconsistente");
            }
            File backup=Files.createTempDirectory(root.toPath(),"FX-").toFile();
            save(backup,Target.INDEX.file,fresh.index);
            save(backup,"previsto.bin",next);
            for(Item it:edits.values()) save(backup,it.t.file,it.bytes);
            session.backup=backup;
            log.note("Cópia interna • "+backup.getName());
            ensure(Arrays.equals(fresh.index,readIndex(p)) && space(p.ask(SPACE))>=needed,"Estado mudou");
            for(Item it:edits.values()) if(!removing.contains(it.t)) {
                ensure(status(p,it.t.check,log)==missing,"Destino ocupado");
                log.note("Instalando "+it.title+" • mantenha o USB conectado");
                session.started=true;
                write(p,it.t,it.bytes);
                ensure(Arrays.equals(it.bytes,readFile(p,it.t.read,it.t.length)),"Módulo divergente");
            }
            checkFiles(p,fresh.installed);
            ensure(Arrays.equals(fresh.index,readIndex(p)) && space(p.ask(SPACE))>=16360,"Índice ou espaço alterado");
            log.note("Atualizando catálogo • não desconecte");
            session.commitIndex(p,log,next);
            // Never delete a module until the catalogue without its ID was read back.
            checkFiles(p,after);
            for(Target t:removing) {
                ensure(Arrays.equals(readIndex(p),next) &&
                    Arrays.equals(edits.get(t).bytes,readFile(p,t.read,t.length)),"Módulo ou índice alterado");
                log.note("Removendo "+edits.get(t).title);
                try { p.send(t.open(true)); } finally { close(p); }
                ensure(status(p,t.check,log)==missing && status(p,CHECK_CAT,log)==0,"Remoção não confirmada");
            }
            Rack finalRack=read(p,log);
            ensure(Arrays.equals(finalRack.index,next) && after.keySet().equals(finalRack.installed.keySet()),
                "Catálogo final divergente");
            for(Item it:after.values()) ensure(it.hash.equals(finalRack.installed.get(it.t).hash),"Módulo final divergente");
            session.verified=true;
            result=finalRack; result.loadCopies(root);
            return result.info;
        }
    }
}
