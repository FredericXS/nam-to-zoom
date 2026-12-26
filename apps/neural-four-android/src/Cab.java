package io.github.fredericxs.neuralfour;

import java.util.*;
import java.util.zip.CRC32;
import java.nio.*;
import java.io.*;
import java.security.*;
import static io.github.fredericxs.neuralfour.Four.ensure;

final class Cab {
    private static final String TEMPLATE="31617b0fc497563d1de7633481e20947a40f1db0236325f5cf8ed15f6e5f0774";
    static final int TAPS=1536, LENGTH=11479;
    static final int SHORT=512, LITE_BYTES=7382;
    private static final String LITE_TEMPLATE="2313593728ee584eebdfe99087ffe19c3be126aa16900d367ea8ed22218ef97d";
    final String sourceHash;
    boolean lite() { return sourceHash!=null; }
    String name() { return lite()?"IR Lite":"IR CAB"; }
    private final byte[] module;
    final String summary, hash;

    static String sha(byte[] b) throws IOException {
        try {
            StringBuilder s=new StringBuilder();
            for(byte v:MessageDigest.getInstance("SHA-256").digest(b))
                s.append(String.format(Locale.ROOT,"%02x",v&255));
            return s.toString();
        } catch(GeneralSecurityException e) { throw new IOException(e); }
    }
    static byte[] bytes(InputStream in,int max) throws IOException {
        ensure(in!=null,"Arquivo indisponível");
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        byte[] part=new byte[8192];
        for(int n;(n=in.read(part))!=-1;) {
            ensure(n>0 && n<=max-buf.size(),"Arquivo vazio ou grande demais");
            buf.write(part,0,n);
        }
        return buf.toByteArray();
    }
    byte[] data() { return module.clone(); }

    Cab(byte[] wav,byte[] template) throws IOException {
        sourceHash=null;
        ensure(sha(template).equals(TEMPLATE),"Molde de gabinete incorreto");
        ByteBuffer b=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        ensure(wav.length>=44 && wav.length<=10485760 && b.getInt(0)==0x46464952 &&
               b.getInt(8)==0x45564157,"Escolha um arquivo WAV mono");
        int fmt=-1, start=-1, size=0, end=b.getInt(4)+8, fmtLen=0;
        ensure(end>=44 && end<=wav.length,"WAV incompleto");
        for(int p=12;p<=end-8;) {
            int id=b.getInt(p), n=b.getInt(p+4);
            p+=8;
            ensure(n>=0 && n<=end-p,"Bloco WAV inválido");
            if(id==0x20746d66) {
                ensure(fmt<0 && n>=16,"Formato WAV inconsistente");
                fmt=p; fmtLen=n;
            } else if(id==0x61746164) {
                ensure(start<0,"WAV com vários blocos de áudio");
                start=p; size=n;
            }
            p+=n+(n&1);
        }
        ensure(fmt>=0 && start>=0 && b.getShort(fmt+2)==1,"Escolha a versão mono do IR");
        int rate=b.getInt(fmt+4), type=b.getShort(fmt)&65535, bits=b.getShort(fmt+14);
        if(type==65534) {
            ensure(fmtLen>=40 && b.getShort(fmt+16)>=22 && b.getInt(fmt+28)==0x00100000
                && b.getInt(fmt+32)==0xaa000080 && b.getInt(fmt+36)==0x719b3800,"WAV extensível inválido");
            type=b.getInt(fmt+24);
        }
        ensure((type==1 && (bits==16 || bits==24 || bits==32)) || (type==3 && bits==32),
               "Use WAV PCM 16/24/32 ou float 32");
        ensure(rate==44100 || rate==48000 || rate==88200 || rate==96000,"Use 44,1, 48, 88,2 ou 96 kHz");
        int stride=bits/8, count=size/stride;
        ensure(b.getShort(fmt+12)==stride && size%stride==0 && count>0 && count<=rate/2,
               "Escolha um IR de até 500 ms");
        double[] input=new double[count];
        for(int i=0,p=start;i<count;i++,p+=stride) {
            double x=type==3 ? b.getFloat(p) : bits==16 ? b.getShort(p)/32768.0 :
                bits==24 ? ((b.getShort(p)&65535)|(b.get(p+2)<<16))/8388608.0 : b.getInt(p)/2147483648.0;
            ensure(Double.isFinite(x) && Math.abs(x)<=32,"Amostras inválidas");
            input[i]=x;
        }
        double[] taps=convert(input,rate);
        double peak=0;
        for(double v:taps) peak=Math.max(peak,Math.abs(v));
        ensure(peak>=1e-7,"IR silencioso");
        int first=0;
        while(Math.abs(taps[first])<peak*1e-4) first++;
        ensure(first<=441,"Retire o silêncio inicial acima de 10 ms");
        double energy=0, tail=0;
        for(int i=first;i<taps.length;i++) {
            double e=taps[i]*taps[i]; energy+=e;
            if(i>=first+TAPS) tail+=e;
        }
        ensure(tail/energy<=0.01,String.format(Locale.ROOT,
            "Cauda de %.2f%% além de 34,83 ms. Escolha um IR mais curto.",100*tail/energy));
        int used=Math.min(TAPS,taps.length-first);
        double[] ir=Arrays.copyOfRange(taps,first,first+TAPS);
        double gain=1/Math.max(1,maxResponse(ir));
        module=template.clone();
        ByteBuffer m=ByteBuffer.wrap(module).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=0;i<TAPS;i++) m.putFloat(3086+i*4,(float)(ir[i]*gain));
        checksum(module);
        hash=sha(module);
        summary=String.format(Locale.ROOT,"%d Hz → 44100 Hz • %d amostras\nAjuste %.2f dB • cauda descartada %.3f%%",
                              rate,used,20*Math.log10(gain),100*tail/energy);
    }

    // Import only the FIR coefficients, after checking the installed module
    // against the full-size template and its CRC. Never transplant code.
    Cab(byte[] original,byte[] full,byte[] lite) throws IOException {
        ensure(sha(full).equals(TEMPLATE) && sha(lite).equals(LITE_TEMPLATE),"Molde de IR inválido");
        ensure(original.length==LENGTH,"Tamanho de IR CAB inesperado");
        sourceHash=sha(original);
        byte[] expected=full.clone();
        System.arraycopy(original,3086,expected,3086,4*TAPS);
        checksum(expected);
        ensure(Arrays.equals(original,expected),"IR CAB diferente do molde 0.2.x");
        ByteBuffer src=ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN);
        double[] ir=new double[SHORT];
        double all=0,kept=0;
        for(int i=0;i<TAPS;i++) {
            double x=src.getFloat(3086+4*i);
            ensure(Double.isFinite(x) && Math.abs(x)<=1.00001,"IR CAB inválido");
            all+=x*x;
            if(i>=SHORT) continue;
            // Smooth the last 32 samples with a half cosine.
            if(i>=SHORT-32) x*=.5+.5*Math.cos(Math.PI*(i-SHORT+32)/31);
            ir[i]=x;
            kept+=x*x;
        }
        ensure(kept>1e-15 && kept>=all*.5,"Sinal insuficiente na janela curta do IR");
        double gain=1/Math.max(1,maxResponse(ir));
        module=lite.clone();
        ByteBuffer m=ByteBuffer.wrap(module).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=0;i<SHORT;i++) m.putFloat(3078+i*4,(float)(ir[i]*gain));
        checksum(module);
        hash=sha(module);
        summary=String.format(Locale.ROOT,
            "512 amostras • 11,61 ms\nEnergia preservada antes do ajuste %.2f%% • %.2f dB\nO corte pode mudar o timbre.",
            100*kept/all,20*Math.log10(gain));
    }
    static void verify(byte[] raw,boolean lite) throws IOException {
        int length=lite?LITE_BYTES:LENGTH, offset=lite?3078:3086, count=lite?SHORT:TAPS;
        ensure(raw.length==length,"Tamanho de gabinete inválido");
        byte[] fixed=raw.clone();
        checksum(fixed);
        ensure(Arrays.equals(raw,fixed),"CRC de gabinete inválido");
        Arrays.fill(fixed,offset,offset+4*count,(byte)0);
        checksum(fixed);
        ensure(sha(fixed).equals(lite?LITE_TEMPLATE:TEMPLATE),"Código de gabinete desconhecido");
        ByteBuffer data=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        double[] taps=new double[count];
        for(int i=0;i<count;i++) {
            taps[i]=data.getFloat(offset+i*4);
            ensure(Math.abs(taps[i])<=1.00001,"Coeficiente inválido");
        }
        double peak=maxResponse(taps);
        ensure(peak>1e-9 && peak<1.0001,"Ganho de gabinete inválido");
    }
    private static void checksum(byte[] raw) {
        CRC32 crc=new CRC32();
        crc.update(raw,12,raw.length-28);
        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).putInt(8,~(int)crc.getValue());
    }

    // Windowed sinc, zero extension, delay compensated. 44.1 kHz stays untouched.
    private static double[] convert(double[] x,int rate) {
        if(rate==44100) return x;
        double ratio=44100.0/rate;
        double[] y=new double[(int)Math.ceil(x.length*ratio)];
        for(int i=0;i<y.length;i++) {
            double center=i/ratio, sum=0, norm=0;
            for(int j=(int)Math.ceil(center-20/ratio);j<=center+20/ratio;j++) {
                double a=(j-center)*ratio*Math.PI;
                double w=(Math.abs(a)<1e-12?1:Math.sin(a)/a)*(.5+.5*Math.cos(a/20));
                norm+=w;
                if(j>=0 && j<x.length) sum+=x[j]*w;
            }
            y[i]=sum/norm;
        }
        return y;
    }
    private static double maxResponse(double[] ir) {
        int n=65536;
        double[] re=new double[n], im=new double[n];
        for(int i=0;i<ir.length;i++) re[Integer.reverse(i)>>>16]=ir[i];
        for(int len=2;len<=n;len<<=1) {
            for(int k=0;k<len/2;k++) {
                double a=-2*Math.PI*k/len,c=Math.cos(a),s=Math.sin(a);
                for(int j=k;j<n;j+=len) {
                    int h=j+len/2;
                    double u=re[h]*c-im[h]*s, v=re[h]*s+im[h]*c;
                    re[h]=re[j]-u; im[h]=im[j]-v;
                    re[j]+=u; im[j]+=v;
                }
            }
        }
        double max=0;
        for(int i=0;i<=n/2;i++) max=Math.max(max,re[i]*re[i]+im[i]*im[i]);
        return Math.sqrt(max);
    }
}
