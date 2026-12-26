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
    static final String VX="b94e94df38159ac8d37ad4b182c74ce58e8aea65ca4237da56210c24130367bf";
    private static final String BANK="15b1891c0ce87b696a8b28374969b498cb7f5bcb52586919588733e4ed6aa672";
    enum Kind {
        AMP(4,2,"N",0x04001787), DRIVE(3,1,"D",0x03001c87);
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
        ensure(values.length==BYTES && label.matches("[A-Z0-9_-]{1,5}"),"Nome ou quantidade de pesos inválida");
        weights=values.clone();
        ByteBuffer f=ByteBuffer.wrap(weights).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=0;i<COUNT;i++) ensure(Math.abs(f.getFloat())<=16,"Peso fora do intervalo do teste");
        ensure(f.getFloat(BYTES-4)==.01f && active(0,3) && active(633,657),"Rede vazia ou escala incompatível");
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
        ensure(!Arrays.equals(weights,Arrays.copyOfRange(existing,OFFSET,OFFSET+BYTES)),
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
        byte[] b=vx.clone();
        String name=kind.prefix+slot+" "+label;
        ByteBuffer buf=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        b[95]=(byte)kind.group;
        buf.putInt(96,id);
        ascii(b,100,11,name);
        ascii(b,11590,12,name);
        if(kind==Kind.DRIVE) {
            // Stock G1X DRIVE uses group 03, DRIVE header and DRV/DRIVE INFO.
            // Keep INFO load (150), DSP code, controls and delay allocation intact.
            ascii(b,111,11,"DRIVE");
            ascii(b,566,12,"DRVDRIVE");
            for(int pos:new int[]{446,504}) ascii(b,pos,50,"Single Compact drive. Use one NAM per patch.");
        }
        System.arraycopy(weights,0,b,OFFSET,BYTES);
        buf.putInt(8,crc(b));
        return b;
    }
}
