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
    final String label, hash;
    private final byte[] weights;
    Nam(byte[] values,String label) throws IOException {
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
    byte[] build(byte[] vx,int slot,int id) throws IOException {
        ensure(VX.equals(Cab.sha(vx)) && slot>=2 && slot<=5 && id==0x04001787+(slot<<8),
                "Molde ou número de amplificador inválido");
        distinct(vx);
        byte[] b=vx.clone();
        byte[] name=("N"+slot+" "+label).getBytes(StandardCharsets.US_ASCII);
        ByteBuffer buf=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(96,id);
        for(int pos:new int[]{100,11590}) {
            Arrays.fill(b,pos,pos+(pos==100?11:12),(byte)0);
            System.arraycopy(name,0,b,pos,name.length);
        }
        System.arraycopy(weights,0,b,OFFSET,BYTES);
        buf.putInt(8,crc(b));
        return b;
    }
}
