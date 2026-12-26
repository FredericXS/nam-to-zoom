package io.github.fredericxs.neuralfour;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.CRC32;

/** Catalogue reader. No write messages are available through Link. */
final class Four {
    enum Request {
        ID("7e7f0601"), ON("52006e52"), OFF("52006e53"),
        SPACE("52006e60290000000000"),
        OPEN("52006e602002000000000000000000464c53545f5345512e5a543200"),
        PATCH_INFO("52006e44"), PATCH_READ("52006e46000000000000"),
        READ_NAM("52006e6020020000000000000000004e325a42414e4b2e5a443200"),
        READ_A2("52006e6020020000000000000000004e325a414d322e5a443200"), CHECK_A2("52006e602500004e325a414d322e5a443200"),
        READ_A3("52006e6020020000000000000000004e325a414d332e5a443200"), CHECK_A3("52006e602500004e325a414d332e5a443200"),
        READ_A4("52006e6020020000000000000000004e325a414d342e5a443200"), CHECK_A4("52006e602500004e325a414d342e5a443200"),
        READ_A5("52006e6020020000000000000000004e325a414d352e5a443200"), CHECK_A5("52006e602500004e325a414d352e5a443200"),
        READ_D1("52006e6020020000000000000000004e325a4452312e5a443200"), CHECK_D1("52006e602500004e325a4452312e5a443200"),
        READ_D2("52006e6020020000000000000000004e325a4452322e5a443200"), CHECK_D2("52006e602500004e325a4452322e5a443200"),
        READ_D3("52006e6020020000000000000000004e325a4452332e5a443200"), CHECK_D3("52006e602500004e325a4452332e5a443200"),
        READ_D4("52006e6020020000000000000000004e325a4452342e5a443200"), CHECK_D4("52006e602500004e325a4452342e5a443200"),
        READ_L1("52006e6020020000000000000000004e325a4c54312e5a443200"), CHECK_L1("52006e602500004e325a4c54312e5a443200"),
        READ_L2("52006e6020020000000000000000004e325a4c54322e5a443200"), CHECK_L2("52006e602500004e325a4c54322e5a443200"),
        READ_L3("52006e6020020000000000000000004e325a4c54332e5a443200"), CHECK_L3("52006e602500004e325a4c54332e5a443200"),
        READ_L4("52006e6020020000000000000000004e325a4c54342e5a443200"), CHECK_L4("52006e602500004e325a4c54342e5a443200"),
        READ_LITE("52006e6020020000000000000000004e325a4c49542e5a443200"),
        CHECK_LITE("52006e602500004e325a4c49542e5a443200"),
        READ_CAB("52006e6020020000000000000000004e325a4341422e5a443200"),
        // Lookup only. The reference filename is not an upload target.
        CHECK_REF("52006e602500004e46434b3032312e5a443200"),
        CHECK_CAB("52006e602500004e325a4341422e5a443200"),
        CHECK_CAT("52006e60250000464c53545f5345512e5a543200"), CHECK_END("52006e6027"),
        STATUS("52006e600500"), BLOCK("52006e6022142f60000c0004000000"),
        CLOSE("52006e60214000000000"), END("52006e6009");
        private final byte[] data;
        Request(String hex) {
            data = new byte[hex.length()/2+2];
            data[0] = (byte)240;
            for (int i=1; i<data.length-1; i++)
                data[i] = (byte)Integer.parseInt(hex.substring(2*i-2,2*i),16);
            data[data.length-1] = (byte)247;
        }
        byte[] wire() { return data.clone(); }
        boolean matches(byte[] b) {
            if (this == ID) return prefix(b,126) && b.length>=5 && b[2]==6 && b[3]==2 && b[4]==82;
            if (this == ON || this == OFF) return prefix(b,82,0,110);
            if (this == PATCH_INFO) return prefix(b,82,0,110,67);
            if (this == PATCH_READ) return prefix(b,82,0,110,69);
            if (this == SPACE) return prefix(b,82,0,110,96,4,41);
            return prefix(b,82,0,110,96);
        }
    }
    interface Link { byte[] ask(Request r) throws IOException; }
    interface Progress { void note(String text); }

    // Android can split SysEx messages across multiple callbacks and interleave real-time bytes.
    static final class Frames {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private boolean active;
        void reset() { bytes.reset(); active=false; }
        byte[] push(int v) {
            v &= 255;
            if (v==240) { reset(); active=true; }
            else if (v==247 && active) {
                byte[] b=bytes.toByteArray();
                reset();
                return b;
            } else if (active && v<248) {
                if (v>=128 || bytes.size()>=16384) reset();
                else bytes.write(v);
            }
            return null;
        }
    }
    static boolean prefix(byte[] b, int... values) {
        if (b==null || b.length<values.length) return false;
        for(int i=0;i<values.length;i++) if ((b[i]&255)!=values[i]) return false;
        return true;
    }
    static void ensure(boolean ok,String why) throws IOException {
        if (!ok) throw new IOException(why);
    }
    static long u35(byte[] b, int i) throws IOException {
        ensure(i>=0 && i+5<=b.length, "Campo incompleto");
        long v=0;
        for(int j=0;j<5;j++) {
            ensure(b[i+j]>=0,"Dados MIDI inválidos");
            v|=(long)b[i+j]<<(7*j);
        }
        return v;
    }
    static void identify(Link link) throws IOException {
        byte[] id=link.ask(Request.ID);
        ensure(prefix(id,126,0,6,2,82,110,0,13,0) && id.length>=13, "Modelo diferente da G1X FOUR");
        String fw=new String(id,9,4,StandardCharsets.US_ASCII);
        ensure(fw.equals("2.00"),"Firmware "+fw+" não homologado para este teste");
    }
    static int space(byte[] b) throws IOException {
        ensure(Request.SPACE.matches(b) && b.length>=20 && b[8]==8 && b[9]==0,"Memória ilegível");
        long total=u35(b,10), free=u35(b,15);
        ensure(total==3087950 && free<=total && free%4090==0,"Memória fora do padrão FOUR 2.00");
        return (int)free;
    }
    static final int SIZE=8502;
    static byte[] readIndex(Link port) throws IOException {
        return readFile(port,Request.OPEN,SIZE);
    }
    static byte[] readFile(Link port,Request open,int expected) throws IOException {
        try {
            port.ask(open);
            port.ask(open);
            return readBlocks(port,expected);
        } finally {
            try { port.ask(Request.CLOSE); } finally { port.ask(Request.END); }
        }
    }
    static byte[] readBlocks(Link port,int expected) throws IOException {
        ByteArrayOutputStream data=new ByteArrayOutputStream(expected);
        for(int i=0;i<=128;i++) {
            port.ask(Request.STATUS);
            port.ask(Request.BLOCK);
            byte[] b=port.ask(Request.STATUS);
            ensure(Request.STATUS.matches(b) && b.length>=10,"Resposta de leitura curta");
            int length=b[8]+128*b[9];
            if (b[4]!=4 || length==0) {
                ensure(data.size()==expected, "Leitura incompleta • "+data.size()+" bytes");
                return data.toByteArray();
            }
            ensure(length>0 && data.size()+length<=expected &&
                   b.length>=15+length+(length+6)/7,"Bloco inválido");
            CRC32 crc=new CRC32();
            for(int p=10,j=0,mask=0;j<length;j++) {
                if(j%7==0) mask=b[p++];
                int v=b[p++] | (((mask>>(6-j%7))&1)<<7);
                data.write(v);
                crc.update(v);
            }
            ensure((u35(b,b.length-5)&0xffffffffL)==(crc.getValue()^0xffffffffL),
                   "Erro de CRC no bloco "+(i+1));
        }
        throw new IOException("Limite de blocos excedido");
    }
    static final class Effect {
        final String name, version;
        final int group, id;
        final boolean installed;
        Effect(String n,String v,int g,int i,boolean f) {
            name=n; version=v; group=g; id=i; installed=f;
        }
        String title() {
            if (id==0x04001787 && name.equals("N2ZBANK.ZD2")) return "NAM  ·  "+name;
            if (id==0x05001887 && name.equals("N2ZLIT.ZD2")) return "IR Lite  ·  "+name;
            if (id==0x05001787 && name.equals("N2ZCAB.ZD2")) return "IR CAB  ·  "+name;
            for(int n=1;n<=4;n++)
                if(id==0x03001c87+(n<<8) && name.equals("N2ZDR"+n+".ZD2")) return "DRIVE D"+n+"  ·  "+name;
            for(int n=1;n<=4;n++)
                if(id==0x03002087+(n<<8) && name.equals("N2ZLT"+n+".ZD2")) return "DRIVE 328 L"+n+"  ·  "+name;
            for(int n=2;n<=5;n++)
                if(id==0x04001787+(n<<8) && name.equals("N2ZAM"+n+".ZD2")) return "AMP N"+n+"  ·  "+name;
            return name;
        }
    }
    static final class Result {
        final List<Effect> effects = new ArrayList<>();
        int free,installed;
        String hash;
        boolean nam,cab,lite;
        byte[] sourceCab;
        String report() {
            return "G1X FOUR 2.00\nLivre "+free+" de 3087950 bytes\nCatálogo "+effects.size()
                +" • Instalados "+installed+"\nNAM "+(nam?"registrado":"ausente")
                +" • IR CAB "+(cab?"registrado":"ausente")
                +" • IR Lite "+(lite?"registrado":"ausente")
                +"\n2 leituras iguais • CRC OK\nSHA256 "+hash;
        }
    }
    private static boolean mark(byte[] b,int p,int c) {
        return p+26<=SIZE && b[p]==c && b[p+1]==c && b[p+2]==c && b[p+3]==0;
    }
    private static String field(byte[] b,int p,int n) throws IOException {
        int len=0;
        while(len<n && b[p+len]!=0) {
            ensure(b[p+len]>=32 && b[p+len]<127,"Texto de efeito inválido");
            len++;
        }
        ensure(len>0,"Campo vazio");
        return new String(b,p,len,StandardCharsets.US_ASCII);
    }
    static Result parse(byte[] b) throws IOException {
        ensure(b.length==SIZE && mark(b,0,62) && b[44]==1 && mark(b,52,60),"Cabeçalho inválido");
        Result r=new Result();
        Set<String> names=new HashSet<>();
        Set<Integer> ids=new HashSet<>();
        int p=78;
        while(mark(b,p,62)) {
            int g=b[p+4]&255;
            p+=26;
            while(p+26<=SIZE && !mark(b,p,60)) {
                String name=field(b,p,12), ver=field(b,p+13,4);
                int id=g<<24|(b[p+21]&255)<<16|(b[p+20]&255)<<8|(b[p+19]&255);
                ensure(b[p+12]==0 && (b[p+22]&255)==g && (b[p+18]==0 || b[p+18]==1)
                       && names.add(name.toUpperCase(Locale.ROOT)) && ids.add(id),"Entrada inconsistente em "+p);
                Effect e=new Effect(name,ver,g,id,b[p+18]==1);
                r.effects.add(e);
                if (e.installed) {
                    r.installed++;
                    if (name.equals("N2ZBANK.ZD2") && id==0x04001787) r.nam=true;
                    if (name.equals("N2ZLIT.ZD2") && id==0x05001887) r.lite=true;
                    if (name.equals("N2ZCAB.ZD2") && id==0x05001787) r.cab=true;
                }
                p+=26;
            }
            ensure(mark(b,p,60) && (b[p+4]&255)==g,"Grupo de efeitos incompleto");
            p+=26;
        }
        ensure(!r.effects.isEmpty(),"Catálogo vazio");
        for(;p<SIZE;p++) ensure(b[p]==0,"Dados fora do catálogo");
        try {
            StringBuilder hex=new StringBuilder();
            for(byte v:MessageDigest.getInstance("SHA-256").digest(b))
                hex.append(String.format(Locale.ROOT,"%02x",v&255));
            r.hash=hex.toString();
        } catch (java.security.NoSuchAlgorithmException ex) { throw new IOException(ex); }
        return r;
    }
    static Result read(Link link, Progress log) throws IOException {
        identify(link);
        log.note("G1X FOUR 2.00 identificada");
        int free;
        Result r;
        byte[] one;
        try {
            link.ask(Request.ON);
            free=space(link.ask(Request.SPACE));
            log.note("Memória livre de "+free+" bytes");
            log.note("Lendo o catálogo • 1 de 2");
            one=readIndex(link);
            log.note("Conferindo o catálogo • 2 de 2");
            ensure(Arrays.equals(one,readIndex(link)),"As leituras do catálogo divergiram");
            r=parse(one);
            if(r.nam && r.cab && !r.lite) {
                log.note("Lendo IR CAB para preparar o IR Lite");
                r.sourceCab=readFile(link,Request.READ_CAB,11479);
            }
        } finally {
            link.ask(Request.OFF);
        }

        r.free=free;
        return r;
    }
}
