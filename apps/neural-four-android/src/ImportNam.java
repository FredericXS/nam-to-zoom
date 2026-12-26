package io.github.fredericxs.neuralfour;

import java.io.IOException;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
import static io.github.fredericxs.neuralfour.Four.ensure;

final class ImportNam {
    private static void require(boolean test) throws IOException {
        ensure(test,"A captura precisa de conversão para Compact de 2 ou 3 canais a 44,1 kHz");
    }
    private static double number(Object value) throws IOException {
        require(value instanceof Number);
        return ((Number)value).doubleValue();
    }
    private static void is(JSONObject obj,String key,int expected) throws IOException {
        require(number(obj.opt(key))==expected);
    }
    private static void one(JSONObject obj,String key) throws IOException {
        if(obj.has(key)) is(obj,key,1);
    }
    private static JSONArray single(JSONObject obj,String key) throws Exception {
        JSONArray a=obj.getJSONArray(key); require(a.length()==1); return a;
    }
    private static boolean off(Object value) {
        return value==null || value==JSONObject.NULL || Boolean.FALSE.equals(value) ||
            (value instanceof JSONObject && Boolean.FALSE.equals(((JSONObject)value).opt("active")));
    }
    static Nam parse(byte[] b,String name) throws IOException {
        if(b.length==19657 && b[0]=='Z') return Nam.bank(b);
        try {
            String s=new String(b,StandardCharsets.UTF_8);
            JSONTokener tok=new JSONTokener(s);
            JSONObject root=new JSONObject(tok);
            require(tok.nextClean()==0);
            int rate=root.optInt("sample_rate",0);
            ensure(rate==44100,"Captura de "+rate+" Hz. Converta para Compact 44,1 kHz antes de instalar.");
            require("SlimmableContainer".equals(root.opt("architecture")) && root.getJSONArray("weights").length()==0);
            JSONObject entry=single(root.getJSONObject("config"),"submodels").getJSONObject(0);
            is(entry,"max_value",1);
            JSONObject net=entry.getJSONObject("model");
            require("WaveNet".equals(net.opt("architecture")));
            is(net,"sample_rate",44100);
            JSONObject cfg=net.getJSONObject("config");
            require(cfg.isNull("head") && cfg.isNull("condition_dsp") && Math.abs(number(cfg.opt("head_scale"))-.01)<1e-8);
            one(cfg,"in_channels");
            JSONObject l=single(cfg,"layers").getJSONObject(0);
            int ch=l.optInt("channels",0);
            require(ch==2 || ch==3);
            is(l,"channels",ch); is(l,"bottleneck",ch); is(l,"input_size",1); is(l,"condition_size",1);
            one(l,"groups_input"); one(l,"groups_input_mixin");
            JSONObject mix=l.getJSONObject("layer1x1"), head=l.getJSONObject("head");
            require(Boolean.TRUE.equals(mix.opt("active")) && Boolean.TRUE.equals(head.opt("bias")));
            is(mix,"groups",1); is(head,"out_channels",1); is(head,"kernel_size",8); one(head,"head_dilation");
            require(l.isNull("slimmable") && off(l.opt("gated")));
            for(String k:new String[]{"head1x1","conv_pre_film","conv_post_film","input_mixin_pre_film",
                    "input_mixin_post_film","activation_pre_film","activation_post_film",
                    "layer1x1_post_film","head1x1_post_film"}) require(off(l.opt(k)));
            int[] ds={1,3,7,17,41,101,239};
            for(String k:new String[]{"kernel_sizes","dilations","activation","gating_mode","secondary_activation"}) {
                if((k.equals("gating_mode") || k.equals("secondary_activation")) && l.isNull(k)) continue;
                JSONArray seq=l.getJSONArray(k); require(seq.length()==14);
                for(int i=0;i<14;i++) {
                    if(k.equals("activation")) {
                        JSONObject a=seq.getJSONObject(i);
                        require("LeakyReLU".equals(a.opt("type")) && Math.abs(number(a.opt("negative_slope"))-.01)<1e-6);
                    } else if(k.equals("gating_mode")) require("none".equals(seq.get(i)));
                    else if(k.equals("secondary_activation")) require(seq.isNull(i));
                    else require(number(seq.get(i))==(k.equals("kernel_sizes")?3:ds[i%7]));
                }
            }
            JSONArray values=net.getJSONArray("weights");
            int count=ch==2?Nam.LIGHT_COUNT:Nam.COUNT;
            require(values.length()==count);
            ByteBuffer weights=ByteBuffer.allocate(count*4).order(ByteOrder.LITTLE_ENDIAN);
            for(int i=0;i<count;i++) weights.putFloat((float)number(values.get(i)));
            String label=name.replaceFirst("(?i)\\.nam$","").toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]","");
            return new Nam(weights.array(),label.isEmpty()?"AMP":label.substring(0,Math.min(label.length(),5)),ch==2?Nam.Kind.LIGHT:Nam.Kind.AMP);
        } catch(IOException e) { throw e; }
        catch(Exception | StackOverflowError e) { throw new IOException("Use um .nam Compact ou N2ZBANK.ZD2 de um modelo"); }
    }
}
