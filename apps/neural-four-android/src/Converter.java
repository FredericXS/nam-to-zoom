package io.github.fredericxs.neuralfour;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.json.*;
import static io.github.fredericxs.neuralfour.Four.ensure;

/** USB-independent. Direct Compact import or local full-model distillation. */
final class Converter {
    interface Listener { boolean update(String phase,int percent); }
    private final Listener listener;
    private final Library library;
    private final File temp;
    private final Library.Mode mode;
    Converter(Library library,File temp,Listener listener) {
        this(library,temp,Library.Mode.FAST,listener);
    }
    Converter(Library library,File temp,Library.Mode mode,Listener listener) {
        this.mode=mode;
        this.library=library; this.temp=temp; this.listener=listener;
    }
    private native double[] distill(String file,int hz,int profile,byte[] output) throws IOException;
    private boolean progress(int phase,int percent,float loss) {
        String[] steps={"Gerando sinal de teste","Processando o NAM original","Treinando o Compact","Conferindo o áudio"};
        int[] start={2,3,25,97,100};
        return listener.update(steps[phase],start[phase]+(start[phase+1]-start[phase])*percent/100);
    }
    private void note(String text,int pct) throws IOException {
        ensure(listener.update(text,pct),"Conversão cancelada");
    }
    Library.Entry prepare(byte[] b,String filename) throws IOException {
        note("Lendo a captura",0);
        ensure(b.length>0 && b.length<=8388608,"Arquivo vazio ou maior que 8 MiB");
        String sourceHash=Cab.sha(b);
        String key=mode.key(sourceHash);
        String name=filename.replaceAll("[\\p{Cntrl}\\p{Cf}]","").trim();
        if(name.length()>120) name=name.substring(0,120);
        Library.Entry saved;
        try { saved=library.fetch(key); } catch(IOException corrupted) { saved=null; }
        if(saved!=null) { note("Já está na biblioteca",100); return saved; }
        Nam nam=null;
        int hz=44100;
        double esr=-1,cor=-1;
        if(b[0]=='Z' || name.toLowerCase(Locale.ROOT).endsWith(".zd2")) nam=Nam.bank(b);
        else {
            try {
                JSONObject root=new JSONObject(new String(b,StandardCharsets.UTF_8));
                Object sample=root.has("sample_rate")?root.get("sample_rate"):Integer.valueOf(48000);
                ensure(sample instanceof Number,"Taxa de amostragem inválida");
                double rate=((Number)sample).doubleValue();
                ensure(rate==44100 || rate==48000,"Use uma captura a 44,1 ou 48 kHz");
                hz=(int)rate;
                String arch=root.getString("architecture");
                ensure(arch.matches("WaveNet|LSTM|Linear|Sequential|SlimmableContainer"),"Arquitetura incompatível");
                if(hz==44100 && arch.equals("SlimmableContainer")) {
                    try { nam=ImportNam.parse(b,name); } catch(IOException otherShape) { /* use NAM Core */ }
                }
            } catch(JSONException | StackOverflowError | RuntimeException ex) {
                throw new IOException("Arquivo NAM inválido");
            }
        }
        if(nam!=null && mode!=Library.Mode.FAST) {
            key=sourceHash;
            try { saved=library.fetch(key); } catch(IOException invalid) { saved=null; }
            if(saved!=null && saved.esr<0) { note("Já está na biblioteca",100); return saved; }
        }
        if(nam==null) {
            note("Preparando o modelo",1);
            byte[] output=new byte[Nam.BYTES];
            File file=File.createTempFile("nf-",".nam",temp);
            try {
                try(FileOutputStream stream=new FileOutputStream(file)) { stream.write(b); }
                System.loadLibrary("neuralfour");
                double[] stats=distill(file.getAbsolutePath(),hz,mode.ordinal(),output);
                ensure(stats!=null && stats.length==2,"Conversão incompleta");
                esr=stats[0]; cor=stats[1];
            } catch(LinkageError unavailable) { throw new IOException("Motor de conversão indisponível neste aparelho"); }
            finally { file.delete(); }
            ensure(esr>=0 && esr<=.05 && cor>=.95 && cor<=1,
                String.format(new Locale("pt","BR"),"Qualidade insuficiente • ESR %.2f%%, correlação %.4f. Instalação bloqueada.",esr*100,cor));
            String label=name.replaceFirst("(?i)\\.nam$","").toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]","");
            nam=new Nam(output,label.isEmpty()?"AMP":label.substring(0,Math.min(5,label.length())));
        }
        Library.Entry entry=new Library.Entry(key,name,nam,hz,esr,cor,esr<0?Library.Mode.FAST:mode);
        note("Salvando na biblioteca",100);
        library.save(entry);
        return entry;
    }
}
