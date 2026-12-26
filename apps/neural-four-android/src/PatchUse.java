package io.github.fredericxs.neuralfour;

import java.io.IOException;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.CRC32;
import static io.github.fredericxs.neuralfour.Four.*;

/** Read-only 0x44 / 0x46 requests. Only inspect effect IDs, including bypassed slots. */
final class PatchUse {
    private static int word(byte[] b,int p) { return b[p]+(b[p+1]<<7); }
    static void check(Install.Port port,Set<Install.Target> removing,Progress log) throws IOException {
        Map<Integer,String> ids=new HashMap<>();
        for(Install.Target t:removing) ids.put(t.id,t.file);
        checkIds(port,ids,log);
    }
    static void checkIds(Install.Port port,Map<Integer,String> removing,Progress log) throws IOException {
        if(removing.isEmpty()) return;
        scan(port,removing,log);
    }
    static Map<Integer,Set<Integer>> scan(Install.Port port,Map<Integer,String> removing,Progress log) throws IOException {
        Map<Integer,Set<Integer>> refs=new HashMap<>();
        log.note("Conferindo referências nos patches salvos");
        byte[] info=port.ask(Request.PATCH_INFO);
        ensure(Request.PATCH_INFO.matches(info) && info.length>=12 && word(info,4)==50,
            "Não foi possível confirmar as 50 memórias. Remoção bloqueada.");
        int size=word(info,6),per=word(info,10);
        ensure(size>=36 && size<=8192 && per>0 && per<=50,"Formato de patch desconhecido");
        for(int i=0;i<50;i++) {
            int bank=i/per,program=i%per;
            byte[] b=port.send(Install.Frame.patch(bank,program));
            ensure(Request.PATCH_READ.matches(b) && b.length>=17 && word(b,6)==bank && word(b,8)==program,
                "Endereço do patch divergente. Remoção bloqueada.");
            int n=word(b,10);
            ensure(n>=36 && n<=size && b.length>=17+n+(n+6)/7,"Patch incompleto. Remoção bloqueada.");
            byte[] data=new byte[n];
            for(int j=0,p=12,mask=0;j<n;j++) {
                if(j%7==0) mask=b[p++];
                data[j]=(byte)(b[p++]|(((mask>>(6-j%7))&1)<<7));
            }
            CRC32 crc=new CRC32(); crc.update(data);
            ensure((u35(b,b.length-5)&0xffffffffL)==(crc.getValue()^0xffffffffL),"CRC de patch inválido");
            for(int id:inspect(data)) {
                if(removing.containsKey(id))
                    throw new IOException(removing.get(id)+" em uso no patch "+(i+10)+" • "+
                        new String(data,26,10,StandardCharsets.US_ASCII).trim()+". Retire o efeito do patch antes de remover.");
                refs.computeIfAbsent(id,k->new TreeSet<>()).add(i+10);
            }
            if(i%10==9) log.note("Patches lidos • "+(i+1)+"/50");
        }
        return refs;
    }
    private static Set<Integer> inspect(byte[] raw) throws IOException {
        Set<Integer> ids=new LinkedHashSet<>();
        ByteBuffer buf=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        ensure(raw.length>=36 && buf.getInt(0)==0x46435450,"Patch sem cabeçalho PTCF");
        int n=buf.getInt(12),length=buf.getInt(4);
        ensure(n>=1 && n<=5 && length>=36+4*n && length<=raw.length,"Estrutura de patch desconhecida");
        for(int i=0;i<n;i++) ids.add(buf.getInt(36+i*4));
        int pos=36+4*n;
        while(pos<=length-8) {
            int tag=buf.getInt(pos),bytes=buf.getInt(pos+4);
            pos+=8;
            ensure(bytes>=0 && bytes<=length-pos,"Bloco de patch inválido");
            if(tag==0x42544445) { // EDTB
                ensure(bytes==n*24,"Tabela de efeitos desconhecida");
                for(int i=0;i<n;i++) ids.add((buf.getInt(pos+24*i)>>>1)&0x1fffffff);
                return ids;
            }
            pos+=bytes;
        }
        throw new IOException("Tabela de efeitos ausente no patch");
    }
}
