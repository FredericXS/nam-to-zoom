package io.github.fredericxs.neuralfour;

import java.io.IOException;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;
import static io.github.fredericxs.neuralfour.Four.ensure;

/** A capture only supplies numbers. The amplifier code comes from the verified local VXTB3. */
final class Nam {
    static final int LENGTH=18560, COUNT=659, OFFSET=12334, BYTES=COUNT*4;
    static final int LIGHT_COUNT=328, LIGHT_BYTES=4*LIGHT_COUNT, LIGHT_OFFSET=8618, LIGHT_LENGTH=13485;
    private static final String LIGHT_HASH="fc4d2062799a23595a28437abb9a47e8304487b8313c42705fbbf05e1f14b33e";
    private static volatile byte[] lightTemplate;
    static void loadLight(java.io.InputStream in) throws IOException {
        byte[] d=Cab.bytes(in,LIGHT_LENGTH);
        ensure(d.length==LIGHT_LENGTH && LIGHT_HASH.equals(Cab.sha(d)),"Molde DRIVE 328 inválido");
        lightTemplate=d;
    }
    static final String VX="b94e94df38159ac8d37ad4b182c74ce58e8aea65ca4237da56210c24130367bf";
    private static final String BANK="15b1891c0ce87b696a8b28374969b498cb7f5bcb52586919588733e4ed6aa672";
    enum Kind {
        AMP(4,2,"N",0x04001787), DRIVE(3,1,"D",0x03001c87), LIGHT(3,1,"L",0x03002087);
        @Override public String toString() { return this==LIGHT?"DRIVE 328":name(); }
        int bytes() { return this==LIGHT?LIGHT_BYTES:BYTES; }
        int offset() { return this==LIGHT?LIGHT_OFFSET:OFFSET; }
        int length() { return this==LIGHT?LIGHT_LENGTH:LENGTH; }
        int minimum() { return 16360+(length()+4089)/4090*4090; }
        final int group,first,base;
        final String prefix;
        Kind(int group,int first,String prefix,int base) {
            this.group=group; this.first=first; this.prefix=prefix; this.base=base;
        }
        int id(int slot) { return base+(slot<<8); }
        boolean accepts(int slot) { return slot>=first && slot<first+4; }
    }
    final Kind kind;
    final String label, hash;
    private final byte[] weights;
    Nam(byte[] values,String label) throws IOException { this(values,label,Kind.AMP); }
    Nam(byte[] values,String label,Kind kind) throws IOException {
        this.kind=kind;
        ensure(values.length==kind.bytes() && label.matches("[A-Z0-9_-]{1,5}"),"Nome ou quantidade de pesos inválida");
        weights=values.clone();
        ByteBuffer f=ByteBuffer.wrap(weights).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=0;i<values.length/4;i++) ensure(Math.abs(f.getFloat())<=16,"Peso fora do intervalo do teste");
        int ch=kind==Kind.LIGHT?2:3, end=values.length/4-2;
        ensure(f.getFloat(values.length-4)==.01f && active(0,ch) && active(end-8*ch,end),"Rede vazia ou escala incompatível");
        this.label=label;
        hash=Cab.sha(weights);
    }
    private boolean active(int from,int end) {
        ByteBuffer f=ByteBuffer.wrap(weights).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=from;i<end;i++) if(f.getFloat(4*i)!=0) return true;
        return false;
    }
    private static int crc(byte[] b) {
        CRC32 c=new CRC32(); c.update(b,12,b.length-28); return ~(int)c.getValue();
    }
    static Nam bank(byte[] b) throws IOException {
        ensure(b.length==19657 && ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).getInt(8)==crc(b),
                "Exige banco Compact v1.2.3 de um modelo com CRC válido");
        byte[] fixed=b.clone();
        Arrays.fill(fixed,8,12,(byte)0);
        Arrays.fill(fixed,12267,14923,(byte)0);
        ensure(BANK.equals(Cab.sha(fixed)) && ByteBuffer.wrap(b).getInt(14903)==0 &&
            new String(b,14915,8,StandardCharsets.US_ASCII).equals("EMPTY\0\0\0"),"Banco incompatível");
        String name=new String(b,14907,8,StandardCharsets.US_ASCII);
        ensure(name.matches("[a-zA-Z0-9_-]{1,5}\\x00+"),"Rótulo do banco inválido");
        return new Nam(Arrays.copyOfRange(b,12267,12267+BYTES),name.trim().toUpperCase(java.util.Locale.ROOT));
    }
    byte[] values() { return weights.clone(); }
    void distinct(byte[] existing) throws IOException {
        if(existing.length!=kind.length()) return;
        ensure(!Arrays.equals(weights,Arrays.copyOfRange(existing,kind.offset(),kind.offset()+kind.bytes())),
                "Essa captura já está na pedaleira");
    }
    private static void ascii(byte[] b,int pos,int length,String text) {
        byte[] a=text.getBytes(StandardCharsets.US_ASCII);
        Arrays.fill(b,pos,pos+length,(byte)0);
        System.arraycopy(a,0,b,pos,a.length);
    }
    byte[] build(byte[] vx,int slot,int id) throws IOException {
        ensure(VX.equals(Cab.sha(vx)) && kind.accepts(slot) && id==kind.id(slot),
                "Molde, categoria ou posição de NAM inválida");
        distinct(vx);
        boolean light=kind==Kind.LIGHT;
        byte[] template=light?lightTemplate:vx;
        ensure(template!=null,"Molde DRIVE 328 indisponível");
        byte[] b=template.clone();
        String name=kind.prefix+slot+" "+label;
        ByteBuffer buf=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        b[95]=(byte)kind.group;
        buf.putInt(96,id);
        ascii(b,100,11,name);
        ascii(b,light?7874:11590,12,name);
        if(kind==Kind.DRIVE) {
            // Stock G1X DRIVE uses group 03, DRIVE header and DRV/DRIVE INFO.
            // Keep INFO load (150), DSP code, controls and delay allocation intact.
            ascii(b,111,11,"DRIVE");
            ascii(b,566,12,"DRVDRIVE");
            for(int pos:new int[]{446,504}) ascii(b,pos,50,"Single Compact drive. Use one NAM per patch.");
        }
        System.arraycopy(weights,0,b,kind.offset(),weights.length);
        buf.putInt(8,crc(b));
        return b;
    }
}
