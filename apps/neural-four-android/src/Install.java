package io.github.fredericxs.neuralfour;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;
import static io.github.fredericxs.neuralfour.Four.*;
import static io.github.fredericxs.neuralfour.Four.Request.*;

/** Shared FOUR file session for the installer and the custom effect manager. */
final class Install {
    private final Nam amp;
    final int slot;
    static int available(Result r,Nam.Kind kind) {
        outer: for(Target t:Target.values()) {
            if(t.kind()!=kind) continue;
            for(Effect e:r.effects) if(e.name.equalsIgnoreCase(t.file) || e.id==t.id) continue outer;
            return t.slot();
        }
        return 0;
    }
    static String backupTarget(File dir) {
        if(dir.getName().startsWith("ZOOM-") && new File(dir,"previsto.bin").isFile()) return "Zoom";
        for(Target t:Target.values()) if(t!=Target.INDEX && new File(dir,t.file).isFile()) return t.file;
        return null;
    }
    String title() { return amp==null?cab.name():amp.kind+" • "+amp.kind.prefix+slot+" "+amp.label; }
    String info() {
        return title()+(amp==null?" • "+cab.summary+"\nSHA256 IR "+cab.hash:" • Compact 44100 Hz\nSHA256 pesos "+amp.hash);
    }
    static final int MINIMUM=28630;
    private Target target() {
        if(amp==null) return cab.lite()?Target.LITE:Target.CAB;
        for(Target t:Target.values()) if(t.kind()==amp.kind && t.slot()==slot) return t;
        throw new IllegalArgumentException("Posição desconhecida");
    }
    interface Port extends Link { byte[] send(Frame frame) throws IOException; }
    static final class Frame {
        private final byte[] data;
        final Request reply;
        private Frame(byte[] payload) { this(payload,STATUS); }
        private Frame(byte[] payload,Request reply) {
            this.reply=reply;
            data=new byte[payload.length+5];
            data[0]=(byte)240; data[1]=82; data[3]=110;
            System.arraycopy(payload,0,data,4,payload.length);
            data[data.length-1]=(byte)247;
        }
        static Frame patch(int bank,int program) {
            return new Frame(new byte[]{70,0,0,(byte)bank,0,(byte)program,0},PATCH_READ);
        }
        static Frame original(Stock.Item item,int op) throws IOException {
            // Only signed-catalogue names. 0 = check, 1 = write, 2 = read, 3 = delete.
            ensure(op>=0 && op<=3 && item.file.matches("[A-Z0-9_-]{1,8}[.]ZD2"),"Arquivo Zoom inválido");
            byte[] name=item.file.getBytes(StandardCharsets.US_ASCII);
            int at=op==0?4:op==3?2:12;
            byte[] b=new byte[at+name.length+1];
            b[0]=96; b[1]=(byte)(op==0?37:op==3?36:32);
            if(at==12) b[2]=(byte)op;
            System.arraycopy(name,0,b,at,name.length);
            return new Frame(b);
        }
        byte[] wire() { return data.clone(); }
    }
    enum Target {
        CAB("N2ZCAB.ZD2",0x05001787,READ_CAB,CHECK_CAB,Cab.LENGTH),
        LITE("N2ZLIT.ZD2",0x05001887,READ_LITE,CHECK_LITE,Cab.LITE_BYTES),
        A2("N2ZAM2.ZD2",0x04001987,READ_A2,CHECK_A2,Nam.LENGTH),
        A3("N2ZAM3.ZD2",0x04001a87,READ_A3,CHECK_A3,Nam.LENGTH),
        A4("N2ZAM4.ZD2",0x04001b87,READ_A4,CHECK_A4,Nam.LENGTH),
        A5("N2ZAM5.ZD2",0x04001c87,READ_A5,CHECK_A5,Nam.LENGTH),
        D1("N2ZDR1.ZD2",Nam.Kind.DRIVE.id(1),READ_D1,CHECK_D1,Nam.LENGTH),
        D2("N2ZDR2.ZD2",Nam.Kind.DRIVE.id(2),READ_D2,CHECK_D2,Nam.LENGTH),
        D3("N2ZDR3.ZD2",Nam.Kind.DRIVE.id(3),READ_D3,CHECK_D3,Nam.LENGTH),
        D4("N2ZDR4.ZD2",Nam.Kind.DRIVE.id(4),READ_D4,CHECK_D4,Nam.LENGTH),
        L1("N2ZLT1.ZD2",Nam.Kind.LIGHT.id(1),READ_L1,CHECK_L1,Nam.LIGHT_LENGTH),
        L2("N2ZLT2.ZD2",Nam.Kind.LIGHT.id(2),READ_L2,CHECK_L2,Nam.LIGHT_LENGTH),
        L3("N2ZLT3.ZD2",Nam.Kind.LIGHT.id(3),READ_L3,CHECK_L3,Nam.LIGHT_LENGTH),
        L4("N2ZLT4.ZD2",Nam.Kind.LIGHT.id(4),READ_L4,CHECK_L4,Nam.LIGHT_LENGTH),
        INDEX("FLST_SEQ.ZT2",0,OPEN,CHECK_CAT,SIZE);
        final int id,length;
        final Request read,check;
        final String file;
        Target(String name,int id,Request read,Request check,int length) {
            file=name; this.id=id; this.read=read; this.check=check; this.length=length;
        }
        Nam.Kind kind() {
            for(Nam.Kind k:Nam.Kind.values()) if((id>>>24)==k.group && k.accepts((id-k.base)>>>8)) return k;
            return null;
        }
        int slot() { return (id-kind().base)>>>8; }
        Frame open(boolean erase) {
            byte[] name=file.getBytes(StandardCharsets.US_ASCII);
            int at=erase?2:12;
            byte[] b=new byte[at+name.length+1];
            b[0]=96; b[1]=(byte)(erase?36:32);
            if(!erase) b[2]=1;
            System.arraycopy(name,0,b,at,name.length);
            return new Frame(b);
        }
    }
    private static Frame block(byte[] bytes,int p,int n) {
        byte[] b=new byte[12+n+(n+6)/7+5];
        b[0]=96; b[1]=35; b[2]=64; b[7]=(byte)(n&127); b[8]=(byte)(n>>7);
        int at=12, mask=0;
        for(int i=0;i<n;i++) {
            if(i%7==0) mask=at++;
            int v=bytes[p+i]&255;
            b[mask]|=(byte)((v>>7)<<(6-i%7));
            b[at++]=(byte)(v&127);
        }
        CRC32 crc=new CRC32(); crc.update(bytes,p,n);
        long tail=crc.getValue()^0xffffffffL;
        for(int i=0;i<5;i++) b[at++]=(byte)((tail>>(7*i))&127);
        return new Frame(b);
    }
    private byte[] addEffect(byte[] old) throws IOException {
        Result before=parse(old);
        ensure(before.nam,"NAM ausente");
        if(amp!=null) ensure(amp.kind.accepts(slot) && available(before,amp.kind)==slot,"Posição de NAM indisponível");
        else ensure(before.cab==cab.lite() && !before.lite,"Combinação de gabinetes inesperada");
        for(Effect e:before.effects)
            ensure(!e.name.equalsIgnoreCase(target().file) && e.id!=target().id,"Efeito já registrado ou ID ocupado");
        int at=-1;
        for(int i=78;i<=SIZE-52;i+=26)
            if(old[i]==60 && old[i+1]==60 && old[i+2]==60 && old[i+3]==0 && old[i+4]==(target().id>>>24)) {
                ensure(at<0,"Grupo duplicado");
                at=i;
            }
        ensure(at>0 && old[SIZE-26]==0,"Sem espaço no catálogo");
        byte[] copy=old.clone();
        System.arraycopy(old,at,copy,at+26,SIZE-at-26);
        Arrays.fill(copy,at,at+26,(byte)0);
        System.arraycopy(target().file.getBytes(StandardCharsets.US_ASCII),0,copy,at,10);
        System.arraycopy("0.01".getBytes(StandardCharsets.US_ASCII),0,copy,at+13,4);
        copy[at+18]=1;
        ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN).putInt(at+19,target().id);
        Result after=parse(copy);
        ensure(after.cab==(before.cab || target()==Target.CAB) &&
               after.lite==(before.lite || target()==Target.LITE) && after.nam && after.installed==before.installed+1 &&
               after.effects.size()==before.effects.size()+1,"Inclusão divergente");
        byte[] restored=copy.clone();
        System.arraycopy(copy,at+26,restored,at,SIZE-at-26);
        Arrays.fill(restored,SIZE-26,SIZE,(byte)0);
        ensure(Arrays.equals(restored,old),"Falha na simulação de remoção");
        return copy;
    }
    private final Cab cab;
    private final String expected;
    private final File root;
    File backup;
    boolean started, indexStarted, verified;
    Install(Cab cab,String expected,File root) {
        amp=null; slot=0;
        this.cab=cab; this.expected=expected; this.root=root;
    }
    Install(Nam amp,int slot,String expected,File root) {
        this.amp=amp; this.slot=slot; this.expected=expected; this.root=root; cab=null;
    }
    static void save(File dir,String name,byte[] bytes) throws IOException {
        File file=new File(dir,name);
        try(FileOutputStream out=new FileOutputStream(file)) {
            out.write(bytes); out.getFD().sync();
        }
        ensure(Arrays.equals(bytes,Files.readAllBytes(file.toPath())),"Falha na cópia local");
    }
    static void close(Link p) throws IOException {
        try { p.ask(CLOSE); } finally { p.ask(END); }
    }
    static long status(Link p,Request check,Progress log) throws IOException {
        String which=check==CHECK_REF?"Referência":null;
        for(Target t:Target.values()) if(check==t.check) which=t.file;
        ensure(which!=null,"Consulta inválida");
        return status(p,check,null,which,log);
    }
    static long status(Port p,Stock.Item item,Progress log) throws IOException {
        return status(p,null,Frame.original(item,0),item.file,log);
    }
    private static long status(Link p,Request check,Frame frame,String which,Progress log) throws IOException {
        try {
            if(check!=null) p.ask(check); else ((Port)p).send(frame);
            byte[] b=p.ask(STATUS);
            // The marker at offset 4 in mock_pedal is not a cross-device
            // invariant. Like file_session.file_check, read the final 5 bytes.
            String shape=String.format(Locale.ROOT,"%s • %d B • tipo %s",which,b.length,
                    b.length>4 ? String.format(Locale.ROOT,"%02X",b[4]&255) : "?");
            ensure(STATUS.matches(b) && b.length>=10,"Resposta de presença incompleta • "+shape);
            long code=u35(b,b.length-5);
            log.note(String.format(Locale.ROOT,"%s • código %08X",shape,code));
            return code;
        } finally {
            try { p.ask(CHECK_END); } finally { close(p); }
        }
    }
    static long checkVacant(Link p,Target t,Progress log) throws IOException {
        // Require a positive control and an independent negative control.
        // A generic nonzero error from checking the cabinet alone is insufficient.
        ensure(status(p,CHECK_CAT,log)==0,"Índice não localizado");
        long missing=status(p,CHECK_REF,log);
        ensure(missing!=0,"Referência de ausência inconclusiva");
        long cab=status(p,t.check,log);
        ensure(cab!=0,t.file+" já existe. Arquivo preservado.");
        ensure(cab==missing,"Código de presença diferente da referência");
        ensure(status(p,CHECK_CAT,log)==0 && status(p,t.check,log)==missing,
               "Presença inconsistente. Arquivos preservados.");
        return missing;
    }
    private byte[] confirmNam(Link p) throws IOException {
        if(cab!=null && cab.lite()) ensure(Cab.sha(readFile(p,READ_CAB,Cab.LENGTH)).equals(cab.sourceHash),
                "O IR CAB original mudou. Operação interrompida.");
        byte[] vx=readFile(p,READ_NAM,Nam.LENGTH);
        ensure(Cab.sha(vx).equals(Nam.VX),"NAM diferente do VXTB3 esperado");
        return vx;
    }
    private Map<Target,String> preserved(Link p,Result before) throws IOException {
        Map<Target,String> state=new EnumMap<>(Target.class);
        if(amp!=null) for(Effect e:before.effects) {
            if(!e.installed) continue;
            for(Target t:Target.values()) {
                if(t==Target.INDEX || t.id!=e.id || !t.file.equals(e.name)) continue;
                byte[] data=readFile(p,t.read,t.length);
                if(t.kind()!=null) amp.distinct(data);
                state.put(t,Cab.sha(data));
            }
        }
        return state;
    }
    static void write(Port p,Target t,byte[] bytes) throws IOException {
        writeFrames(p,t.open(true),t.open(false),bytes);
    }
    static void writeOriginal(Port p,Stock.Item item,byte[] bytes) throws IOException {
        item.verify(bytes);
        writeFrames(p,Frame.original(item,3),Frame.original(item,1),bytes);
    }
    private static void writeFrames(Port p,Frame erase,Frame open,byte[] bytes) throws IOException {
        try {
            p.send(erase);
            p.send(open);
            p.ask(STATUS);
            for(int offset=0;offset<bytes.length;offset+=512) {
                p.send(block(bytes,offset,Math.min(512,bytes.length-offset)));
                p.ask(STATUS);
            }
        } finally { close(p); }
    }
    Stock.Job stock;
    Install(Stock.Job job,File root) {
        stock=job; this.root=root; amp=null; slot=0; cab=null; expected=null;
    }
    boolean query() { return stock!=null?stock.query():manager!=null && manager.query(); }
    String description() { return stock!=null?stock.description:manager!=null?manager.description:info(); }
    Rack.Job manager;
    Install(Rack.Job job,File root) {
        manager=job; this.root=root; amp=null; slot=0; cab=null; expected=null;
    }
    void commitIndex(Port port,Progress log,byte[] next) throws IOException {
        started=true;
        indexStarted=true;
        for(int attempt=1;;attempt++) {
            try {
                write(port,Target.INDEX,next);
                ensure(Arrays.equals(next,readIndex(port)),"Catálogo divergente");
                return;
            } catch(IOException e) {
                if(attempt==3) throw e;
                close(port);
                ensure(space(port.ask(SPACE))>=16360,"Sem margem para a nova tentativa");
                log.note("Repetindo verificação do índice • "+(attempt+1));
            }
        }
    }
    Result run(Port port,Progress log) throws IOException {
        ensure(!started,"Sessão já usada");
        identify(port);
        try {
            port.ask(ON);
            if(stock!=null) return stock.run(this,port,root,log);
            if(manager!=null) return manager.run(this,port,root,log);
            log.note("Conferindo catálogo e VXTB3");
            byte[] old=readIndex(port);
            ensure(Cab.sha(old).equals(expected) && Arrays.equals(old,readIndex(port)),
                   "O catálogo mudou. Consulte novamente.");
            byte[] next=addEffect(old);
            ensure(space(port.ask(SPACE))>=(amp==null?MINIMUM:amp.kind.minimum()),"Espaço insuficiente");
            byte[] vx=confirmNam(port);
            Result before=parse(old);
            byte[] module=amp==null?cab.data():amp.build(vx,slot,target().id);
            Map<Target,String> keep=preserved(port,before);
            long absent=checkVacant(port,target(),log);
            ensure(module.length==target().length && (amp!=null || Cab.sha(module).equals(cab.hash)),"Módulo alterado");
            File dir=Files.createTempDirectory(root.toPath(),amp==null?"IR-":"NAM-").toFile();
            save(dir,Target.INDEX.file,old);
            save(dir,"previsto.bin",next);
            save(dir,target().file,module);
            backup=dir;
            log.note("Cópia interna • "+dir.getName());
            ensure(Arrays.equals(old,readIndex(port)) && status(port,target().check,log)==absent,
                   "Estado alterado antes da transferência");
            log.note("Gravando "+title()+" • mantenha o USB conectado");
            started=true;
            write(port,target(),module);
            ensure(Arrays.equals(module,readFile(port,target().read,module.length)),"Módulo divergente • índice preservado");
            confirmNam(port);
            ensure(Arrays.equals(old,readIndex(port)) && space(port.ask(SPACE))>=16360,
                   "Índice ou espaço alterado");
            log.note("Módulo conferido • atualizando catálogo");
            commitIndex(port,log,next);
            confirmNam(port);
            ensure(Arrays.equals(module,readFile(port,target().read,module.length)),"Falha na releitura do módulo");
            ensure(keep.equals(preserved(port,before)),"Um módulo anterior mudou");
            byte[] last=readIndex(port);
            ensure(Arrays.equals(last,next),"Catálogo final divergente");
            Result result=parse(last);
            result.free=space(port.ask(SPACE));
            verified=true;
            return result;
        } finally {
            if(!indexStarted || verified) port.ask(OFF);
        }
    }
}
