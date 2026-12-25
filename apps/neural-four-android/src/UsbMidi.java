package io.github.fredericxs.neuralfour;

import android.content.Context;
import android.hardware.usb.*;
import android.media.midi.*;
import android.os.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

final class UsbMidi {
    private static final int ZOOM=0x1686;
    private final MidiManager midi;
    private final UsbManager usb;
    private final Four.Progress log;
    UsbMidi(Context context,Four.Progress progress) {
        midi=context.getSystemService(MidiManager.class);
        usb=context.getSystemService(UsbManager.class);
        log=progress;
    }

    @SuppressWarnings("deprecation")
    private MidiDeviceInfo find() throws IOException {
        Four.ensure(usb!=null,"USB host indisponível");
        int found=0;
        for (UsbDevice d:usb.getDeviceList().values()) {
            if (d.getVendorId()!=ZOOM) continue;
            found++;
            log.note(String.format(Locale.ROOT,"USB %04X:%04X • %d interfaces",ZOOM,d.getProductId(),d.getInterfaceCount()));
        }
        Four.ensure(found>0,"Zoom ausente. Confira o OTG, a alimentação e o cabo USB de dados.");
        Four.ensure(found==1,"Deixe apenas uma Zoom conectada.");
        Four.ensure(midi!=null,"O serviço MIDI do Android está indisponível.");
        MidiDeviceInfo selected=null;
        // getDevices() enumerates byte-stream ports, not MIDI 2.0 UMP ports.
        for(MidiDeviceInfo d:midi.getDevices()) {
            if(d.getType()!=MidiDeviceInfo.TYPE_USB) continue;
            Bundle p=d.getProperties();
            UsbDevice u=p.getParcelable(MidiDeviceInfo.PROPERTY_USB_DEVICE);
            String name=p.getString(MidiDeviceInfo.PROPERTY_NAME,"")+" "+p.getString(MidiDeviceInfo.PROPERTY_PRODUCT,"");
            if(u!=null ? u.getVendorId()!=ZOOM : !name.toUpperCase(Locale.ROOT).contains("ZOOM G")) continue;
            log.note("MIDI USB • "+d.getInputPortCount()+" entradas / "+d.getOutputPortCount()+" saídas");
            if (d.getInputPortCount()==0 || d.getOutputPortCount()==0) continue;
            Four.ensure(selected==null,"Mais de uma interface Zoom disponível.");
            selected=d;
        }
        Four.ensure(selected!=null,"USB detectado, sem porta MIDI. Aguarde 5 segundos e tente novamente.");
        return selected;
    }

    private MidiDevice open(MidiDeviceInfo info) throws IOException,InterruptedException {
        CompletableFuture<MidiDevice> f=new CompletableFuture<>();
        midi.openDevice(info,device->{
            if(!f.complete(device) && device!=null) {
                try { device.close(); } catch(IOException ignored) {}
            }
        },new Handler(Looper.getMainLooper()));
        try {
            MidiDevice device=f.get(5,TimeUnit.SECONDS);
            Four.ensure(device!=null,"O Android recusou a abertura MIDI.");
            return device;
        } catch (TimeoutException | ExecutionException ex) {
            throw new IOException("Tempo esgotado ao abrir MIDI");
        } finally {
            f.cancel(false);
        }
    }

    static final class NoIdentity extends IOException {
        NoIdentity() { super("Sem resposta ao pedido de identidade"); }
    }
    static final class Port extends MidiReceiver implements Four.Link {
        private final MidiInputPort sender;
        private final Four.Frames frames=new Four.Frames();
        private final BlockingQueue<byte[]> replies=new ArrayBlockingQueue<>(32);
        Port(MidiInputPort sender) { this.sender=sender; }
        @Override public synchronized void onSend(byte[] msg,int offset,int count,long timestamp) {
            for(int i=offset;i<offset+count;i++) {
                byte[] b=frames.push(msg[i]);
                if(b!=null) replies.offer(b);
            }
        }
        @Override public byte[] ask(Four.Request command) throws IOException {
            synchronized(this) { frames.reset(); replies.clear(); }
            byte[] msg=command.wire();
            sender.send(msg,0,msg.length);
            long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);
            try {
                for(;;) {
                    long remaining=limit-System.nanoTime();
                    if (remaining<=0) break;
                    byte[] b=replies.poll(remaining,TimeUnit.NANOSECONDS);
                    if (b==null) break;
                    if (command.matches(b)) return b;
                }
            } catch(InterruptedException ex) {
                throw new IOException("Leitura interrompida",ex);
            }
            if(command==Four.Request.ID) throw new NoIdentity();
            throw new IOException("Sem resposta MIDI • "+command);
        }
    }

    Four.Result scan() throws IOException, InterruptedException {
        MidiDeviceInfo info=find();
        int count=Math.min(2,Math.min(info.getInputPortCount(),info.getOutputPortCount()));
        try(MidiDevice dev=open(info)) {
            for(int n=0;n<count;n++) {
                log.note("Consultando a porta MIDI "+(n+1));
                try(MidiInputPort in=dev.openInputPort(n); MidiOutputPort out=dev.openOutputPort(n)) {
                    if(in==null || out==null) { log.note("Porta ocupada"); continue; }
                    Port port=new Port(in);
                    out.connect(port);
                    try { return Four.read(port,log); }
                    catch(NoIdentity timeout) { log.note(timeout.getMessage()); }
                    finally { out.disconnect(port); }
                }
            }
        }
        throw new IOException("Sem identificação. Feche outros apps MIDI e confira o modo normal da G1X.");
    }
}
