package io.github.fredericxs.neuralfour;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.json.*;
import static io.github.fredericxs.neuralfour.Four.ensure;

/** One atomic file per original and training mode. Only this app can write the library. */
final class Library {
    enum Mode {
        FAST("Rápido","54 s • 20 mil ajustes"),
        BALANCED("Equilibrado","96 s • 40 mil ajustes"),
        HIGH("Alta fidelidade","190 s • 80 mil ajustes");
        final String title,description;
        Mode(String title,String description) { this.title=title; this.description=description; }
        String key(String sourceHash) throws IOException {
            // Preserve the 0.5.0 cache verbatim for fast conversions.
            return this==FAST?sourceHash:Cab.sha((name()+"/v1/"+sourceHash).getBytes(StandardCharsets.US_ASCII));
        }
    }
    final File dir;
    Library(File root) {
        dir=new File(root,"compact-v1");
        dir.mkdirs();
    }
    static final class Entry {
        final String key,source;
        final Nam nam;
        final int rate;
        final Mode mode;
        final double esr,cor;
        Entry(String key,String source,Nam nam,int rate,double esr,double cor,Mode mode) throws IOException {
            ensure(key.matches("[0-9a-f]{64}") && (rate==48000 || rate==44100),"Dados da captura inválidos");
            ensure((esr==-1 && cor==-1 && rate==44100) ||
                   (esr>=0 && esr<=.05 && cor>=.95 && cor<=1),"Conversão fora do limite");
            this.mode=mode; this.key=key; this.source=source; this.nam=nam; this.rate=rate; this.esr=esr; this.cor=cor;
        }
        String profile() { return esr<0?"Direto":mode.title; }
        String metrics() {
            return esr<0?"Compact original  •  44,1 kHz":
                String.format(new Locale("pt","BR"),"ESR %.2f%%   •   Correlação %.4f",esr*100,cor);
        }
        Entry rename(String label) throws IOException {
            return new Entry(key,source,new Nam(nam.values(),label,nam.kind),rate,esr,cor,mode);
        }
        Entry categorize(Nam.Kind kind) throws IOException {
            ensure(kind.bytes()==nam.kind.bytes(),"Reimporte o original para trocar o tamanho do modelo");
            return new Entry(key,source,new Nam(nam.values(),nam.label,kind),rate,esr,cor,mode);
        }
        byte[] export() throws JSONException {
            int ch=nam.kind==Nam.Kind.LIGHT?2:3;
            JSONObject l=new JSONObject().put("input_size",1).put("condition_size",1)
                .put("channels",ch).put("bottleneck",ch).put("groups_input",1).put("groups_input_mixin",1)
                .put("layer1x1",new JSONObject().put("active",true).put("groups",1))
                .put("head1x1",new JSONObject().put("active",false).put("out_channels",1).put("groups",1))
                .put("head",new JSONObject().put("out_channels",1).put("kernel_size",8).put("bias",true));
            int[] ds={1,3,7,17,41,101,239};
            JSONArray ks=new JSONArray(), dil=new JSONArray(), acts=new JSONArray(), gates=new JSONArray(), sec=new JSONArray();
            for(int i=0;i<14;i++) {
                ks.put(3); dil.put(ds[i%7]); gates.put("none"); sec.put(JSONObject.NULL);
                acts.put(new JSONObject().put("type","LeakyReLU").put("negative_slope",.01));
            }
            l.put("kernel_sizes",ks).put("dilations",dil).put("activation",acts)
                .put("gating_mode",gates).put("secondary_activation",sec);
            JSONArray w=new JSONArray();
            ByteBuffer weights=ByteBuffer.wrap(nam.values()).order(ByteOrder.LITTLE_ENDIAN);
            while(weights.hasRemaining()) w.put((double)weights.getFloat());
            JSONObject net=base("WaveNet").put("config",new JSONObject().put("head",JSONObject.NULL)
                .put("head_scale",.01).put("layers",new JSONArray().put(l))).put("weights",w);
            JSONObject group=new JSONObject().put("model",net).put("max_value",1);
            JSONObject root=base("SlimmableContainer").put("weights",new JSONArray())
                .put("config",new JSONObject().put("submodels",new JSONArray().put(group)));
            return root.toString().getBytes(StandardCharsets.UTF_8);
        }
        private JSONObject base(String type) throws JSONException {
            return new JSONObject().put("version","0.7.0").put("architecture",type).put("sample_rate",44100)
                .put("metadata",new JSONObject().put("name",nam.label).put("neural_four_category",nam.kind.name()));
        }
    }
    private File target(String hash) { return new File(dir,hash+".compact"); }
    Entry fetch(String key) throws IOException {
        if(!key.matches("[0-9a-f]{64}") || !target(key).isFile()) return null;
        byte[] saved;
        try(InputStream in=new FileInputStream(target(key))) { saved=Cab.bytes(in,8192); }
        ensure(saved.length>64+Nam.LIGHT_BYTES,"Cópia incompleta");
        byte[] raw=Arrays.copyOfRange(saved,64,saved.length);
        ensure(Cab.sha(raw).equals(new String(saved,0,64,StandardCharsets.US_ASCII)),"Cópia alterada");
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(raw))) {
            ensure(key.equals(in.readUTF()),"Captura trocada");
            String name=in.readUTF(), label=in.readUTF();
            int hz=in.readInt(); double e=in.readDouble(),c=in.readDouble();
            boolean light=in.available()==Nam.LIGHT_BYTES+2;
            byte[] values=new byte[light?Nam.LIGHT_BYTES:Nam.BYTES]; in.readFully(values);
            int code=in.read();
            ensure(code<Mode.values().length,"Modo inválido");
            Mode mode=code==-1?Mode.FAST:Mode.values()[code];
            // Versions through 0.7 either omit the mode or end immediately after it.
            int category=in.read();
            ensure((light?category==2:category==-1 || category==1) && in.read()==-1,"Categoria inválida");
            Nam.Kind kind=light?Nam.Kind.LIGHT:category==1?Nam.Kind.DRIVE:Nam.Kind.AMP;
            return new Entry(key,name,new Nam(values,label,kind),hz,e,c,mode);
        }
    }
    List<Entry> entries() {
        List<Entry> list=new ArrayList<>();
        File[] files=dir.listFiles((d,n)->n.matches("[a-f0-9]{64}\\.compact"));
        if(files!=null) {
            Arrays.sort(files,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
            for(File f:files) try {
                Entry entry=fetch(f.getName().substring(0,64));
                if(entry!=null) list.add(entry);
            } catch(IOException ignored) { /* Never offer a corrupt conversion. */ }
        }
        return list;
    }
    void save(Entry entry) throws IOException {
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(buffer)) {
            out.writeUTF(entry.key); out.writeUTF(entry.source); out.writeUTF(entry.nam.label);
            out.writeInt(entry.rate); out.writeDouble(entry.esr); out.writeDouble(entry.cor);
            out.write(entry.nam.values());
            if(entry.mode!=Mode.FAST || entry.nam.kind!=Nam.Kind.AMP) out.writeByte(entry.mode.ordinal());
            if(entry.nam.kind!=Nam.Kind.AMP) out.writeByte(entry.nam.kind==Nam.Kind.LIGHT?2:1);
        }
        byte[] bytes=buffer.toByteArray();
        File tmp=File.createTempFile("new-",".tmp",dir);
        try {
            try(FileOutputStream out=new FileOutputStream(tmp)) {
                out.write(Cab.sha(bytes).getBytes(StandardCharsets.US_ASCII));
                out.write(bytes); out.getFD().sync();
            }
            Files.move(tmp.toPath(),target(entry.key).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            Entry read=fetch(entry.key);
            ensure(read!=null && read.nam.kind==entry.nam.kind && read.nam.hash.equals(entry.nam.hash),"Falha ao salvar o Compact");
        } finally { tmp.delete(); }
    }
    boolean remove(Entry entry) { return target(entry.key).delete(); }
}
