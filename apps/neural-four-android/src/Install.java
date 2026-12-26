package io.github.fredericxs.neuralfour;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;
import static io.github.fredericxs.neuralfour.Four.*;
import static io.github.fredericxs.neuralfour.Four.Request.*;

/** Explicit one-cabinet trial. Only the CAB module and its amended catalogue can be written. */
final class Install {
    private static final String VX="b94e94df38159ac8d37ad4b182c74ce58e8aea65ca4237da56210c24130367bf";
    static final int MINIMUM=28630;
    private Target target() { return cab.lite()?Target.LITE:Target.CAB; }
    interface Port extends Link { byte[] send(Frame frame) throws IOException; }
    static final class Frame {
        private final byte[] data;
        private Frame(byte[] payload) {
            data=new byte[payload.length+5];
            data[0]=(byte)240; data[1]=82; data[3]=110;
            System.arraycopy(payload,0,data,4,payload.length);
            data[data.length-1]=(byte)247;
        }
        byte[] wire() { return data.clone(); }
    }
    private enum Target {
        CAB("N2ZCAB.ZD2",0x05001787,READ_CAB,CHECK_CAB,Cab.LENGTH),
        LITE("N2ZLIT.ZD2",0x05001887,READ_LITE,CHECK_LITE,Cab.LITE_BYTES),
        INDEX("FLST_SEQ.ZT2",0,OPEN,CHECK_CAT,SIZE);
        final int id,length;
        final Request read,check;
        final String file;
        Target(String name,int id,Request read,Request check,int length) {
            file=name; this.id=id; this.read=read; this.check=check; this.length=length;
        }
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
    private byte[] addCab(byte[] old) throws IOException {
        Result before=parse(old);
        ensure(before.nam,"NAM ausente");
        ensure(before.cab==cab.lite() && !before.lite,"Combinação de gabinetes inesperada");
        for(Effect e:before.effects)
            ensure(!e.name.equalsIgnoreCase(target().file) && e.id!=target().id,"IR já registrado ou ID ocupado");
        int at=-1;
        for(int i=78;i<=SIZE-52;i+=26)
            if(old[i]==60 && old[i+1]==60 && old[i+2]==60 && old[i+3]==0 && old[i+4]==5) {
                ensure(at<0,"Grupo CABINET duplicado");
                at=i;
            }
        ensure(at>0 && old[SIZE-26]==0,"Sem espaço no grupo CABINET");
        byte[] copy=old.clone();
        System.arraycopy(old,at,copy,at+26,SIZE-at-26);
        Arrays.fill(copy,at,at+26,(byte)0);
        System.arraycopy(target().file.getBytes(StandardCharsets.US_ASCII),0,copy,at,10);
        System.arraycopy("0.01".getBytes(StandardCharsets.US_ASCII),0,copy,at+13,4);
        copy[at+18]=1;
        ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN).putInt(at+19,target().id);
        Result after=parse(copy);
        ensure(after.cab && after.lite==cab.lite() && after.nam && after.installed==before.installed+1 &&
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
        this.cab=cab; this.expected=expected; this.root=root;
    }
    private void save(File dir,String name,byte[] bytes) throws IOException {
        File file=new File(dir,name);
        try(FileOutputStream out=new FileOutputStream(file)) {
            out.write(bytes); out.getFD().sync();
        }
        ensure(Arrays.equals(bytes,Files.readAllBytes(file.toPath())),"Falha na cópia local");
    }
    private static void close(Link p) throws IOException {
        try { p.ask(CLOSE); } finally { p.ask(END); }
    }
    private static long status(Link p,Request check,Progress log) throws IOException {
        ensure(check==CHECK_LITE || check==CHECK_CAT || check==CHECK_CAB || check==CHECK_REF,"Consulta inválida");
        String which=check==CHECK_LITE?"IR Lite":check==CHECK_CAT?"Índice":check==CHECK_CAB?"IR CAB":"Referência";
        try {
            p.ask(check);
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
    private long checkVacant(Link p,Progress log) throws IOException {
        // Require a positive control and an independent negative control.
        // A generic nonzero error from checking the cabinet alone is insufficient.
        ensure(status(p,CHECK_CAT,log)==0,"Índice não localizado");
        long missing=status(p,CHECK_REF,log);
        ensure(missing!=0,"Referência de ausência inconclusiva");
        long cab=status(p,target().check,log);
        ensure(cab!=0,target().file+" já existe. Arquivo preservado.");
        ensure(cab==missing,"Código de presença diferente da referência");
        ensure(status(p,CHECK_CAT,log)==0 && status(p,target().check,log)==missing,
               "Presença inconsistente. Arquivos preservados.");
        return missing;
    }
    private void confirmNam(Link p) throws IOException {
        if(cab.lite()) ensure(Cab.sha(readFile(p,READ_CAB,Cab.LENGTH)).equals(cab.sourceHash),
                "O IR CAB original mudou. Operação interrompida.");
        ensure(Cab.sha(readFile(p,READ_NAM,18560)).equals(VX),"NAM diferente do VXTB3 esperado");
    }
    private static void write(Port p,Target t,byte[] bytes) throws IOException {
        try {
            p.send(t.open(true));
            p.send(t.open(false));
            p.ask(STATUS);
            for(int offset=0;offset<bytes.length;offset+=512) {
                p.send(block(bytes,offset,Math.min(512,bytes.length-offset)));
                p.ask(STATUS);
            }
        } finally { close(p); }
    }
    Result run(Port port,Progress log) throws IOException {
        ensure(!started,"Sessão já usada");
        identify(port);
        try {
            port.ask(ON);
            log.note("Conferindo catálogo e VXTB3");
            byte[] old=readIndex(port);
            ensure(Cab.sha(old).equals(expected) && Arrays.equals(old,readIndex(port)),
                   "O catálogo mudou. Consulte novamente.");
            byte[] next=addCab(old);
            confirmNam(port);
            ensure(space(port.ask(SPACE))>=MINIMUM,"Espaço insuficiente para o IR");
            long absent=checkVacant(port,log);
            byte[] module=cab.data();
            ensure(module.length==target().length && Cab.sha(module).equals(cab.hash),"IR alterado");
            File dir=Files.createTempDirectory(root.toPath(),"IR-").toFile();
            save(dir,Target.INDEX.file,old);
            save(dir,"previsto.bin",next);
            save(dir,target().file,module);
            backup=dir;
            log.note("Cópia interna • "+dir.getName());
            ensure(Arrays.equals(old,readIndex(port)) && status(port,target().check,log)==absent,
                   "Estado alterado antes da transferência");
            log.note("Gravando "+cab.name()+" • mantenha o USB conectado");
            started=true;
            write(port,target(),module);
            ensure(Arrays.equals(module,readFile(port,target().read,module.length)),"IR divergente • índice preservado");
            confirmNam(port);
            ensure(Arrays.equals(old,readIndex(port)) && space(port.ask(SPACE))>=16360,
                   "Índice ou espaço alterado");
            log.note("IR conferido • atualizando catálogo");
            indexStarted=true;
            for(int attempt=1;;attempt++) {
                try {
                    write(port,Target.INDEX,next);
                    ensure(Arrays.equals(next,readIndex(port)),"Catálogo divergente");
                    break;
                } catch(IOException e) {
                    if(attempt==3) throw e;
                    // Do not start another replacement if the connection is gone.
                    close(port);
                    ensure(space(port.ask(SPACE))>=16360,"Sem margem para a nova tentativa");
                    log.note("Repetindo verificação do índice • "+(attempt+1));
                }
            }
            confirmNam(port);
            ensure(Arrays.equals(module,readFile(port,target().read,module.length)),"Falha na releitura do IR");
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
