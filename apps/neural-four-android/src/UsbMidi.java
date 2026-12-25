package io.github.fredericxs.neuralfour;

import android.content.Context;
import android.hardware.usb.*;
import android.media.midi.*;
import android.os.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

final class UsbMidi {
    private final MidiManager midi;
    private final UsbManager usb;
    private final Four.Progress log;
    UsbMidi(Context context,Four.Progress progress) {
        midi=context.getSystemService(MidiManager.class);
        usb=context.getSystemService(UsbManager.class);
        log=progress;
    }

    private static String description(UsbDevice d) {
        try { return d.getManufacturerName()+" "+d.getProductName(); }
        catch(SecurityException ignored) { return ""; }
    }

    @SuppressWarnings("deprecation")
    private MidiDeviceInfo find() throws IOException, InterruptedException {
        long deadline=SystemClock.elapsedRealtime()+6000;
        String last="";
        do {
            Map<String,UsbDevice> devices=Collections.emptyMap();
            StringBuilder desc=new StringBuilder();
            try {
                if(usb!=null) devices=usb.getDeviceList();
            } catch(SecurityException ex) { desc.append("Lista USB restrita • "); }
            desc.append("USB host • ").append(devices.size()).append(" dispositivo(s)");
            List<UsbDevice> zoom=new ArrayList<>();
            for (UsbDevice d:devices.values()) {
                boolean match=Discovery.candidate(d.getVendorId(),description(d));
                desc.append(String.format(Locale.ROOT,"\nUSB %04X:%04X • %d interfaces%s",
                    d.getVendorId(),d.getProductId(),d.getInterfaceCount(),match?" • Zoom":""));
                if(match) zoom.add(d);
                for(int i=0;i<d.getInterfaceCount();i++) {
                    UsbInterface face=d.getInterface(i);
                    desc.append(String.format(Locale.ROOT,"\n  IF %d • %02X/%02X/%02X • %d EP",
                         face.getId(),face.getInterfaceClass(),face.getInterfaceSubclass(),
                         face.getInterfaceProtocol(),face.getEndpointCount()));
                }
            }
            int count=0;
            List<MidiDeviceInfo> candidates=new ArrayList<>();
            try {
                if(midi!=null) for(MidiDeviceInfo d:midi.getDevices()) {
                    if(d.getType()!=MidiDeviceInfo.TYPE_USB) continue;
                    count++;
                    Bundle props=d.getProperties();
                    UsbDevice u=props.getParcelable(MidiDeviceInfo.PROPERTY_USB_DEVICE);
                    String name=props.getString(MidiDeviceInfo.PROPERTY_NAME,"")+" "+
                        props.getString(MidiDeviceInfo.PROPERTY_PRODUCT,"")+" "+
                        props.getString(MidiDeviceInfo.PROPERTY_MANUFACTURER,"");
                    boolean match=Discovery.candidate(u==null?-1:u.getVendorId(),
                            name+" "+(u==null?"":description(u)));
                    if(!match && zoom.size()==1 && u!=null && u.getDeviceId()==zoom.get(0).getDeviceId())
                        match=true;
                    desc.append("\nMIDI USB • ").append(d.getInputPortCount()).append(" entradas / ")
                        .append(d.getOutputPortCount()).append(" saídas").append(match?" • Zoom":"");
                    if(match && d.getInputPortCount()>0 && d.getOutputPortCount()>0) candidates.add(d);
                }
            } catch(SecurityException ex) { desc.append("\nAcesso MIDI restrito"); }
            if(count==0) desc.append(midi==null?"\nServiço MIDI indisponível":"\nMIDI USB • 0 dispositivos");
            String snapshot=desc.toString();
            if(!snapshot.equals(last)) { log.note(snapshot); last=snapshot; }
            Four.ensure(zoom.size()<=1 && candidates.size()<=1,"Conecte apenas uma Zoom por vez.");
            if(candidates.size()==1) return candidates.get(0);
            if(SystemClock.elapsedRealtime()>=deadline) {
                throw new IOException(Discovery.failure(devices.size(),zoom.size(),count));
            }
            Thread.sleep(500);
        } while(true);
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
    static final class Port extends MidiReceiver implements Install.Port {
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
            return exchange(command,command.wire());
        }
        @Override public byte[] send(Install.Frame frame) throws IOException {
            return exchange(Four.Request.STATUS,frame.wire());
        }
        private byte[] exchange(Four.Request command,byte[] msg) throws IOException {
            synchronized(this) { frames.reset(); replies.clear(); }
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

    Four.Result scan(Install job) throws IOException, InterruptedException {
        MidiDeviceInfo info=find();
        int count=Math.min(2,Math.min(info.getInputPortCount(),info.getOutputPortCount()));
        try(MidiDevice dev=open(info)) {
            for(int n=0;n<count;n++) {
                log.note("Consultando a porta MIDI "+(n+1));
                try(MidiInputPort in=dev.openInputPort(n); MidiOutputPort out=dev.openOutputPort(n)) {
                    if(in==null || out==null) { log.note("Porta ocupada"); continue; }
                    Port port=new Port(in);
                    out.connect(port);
                    try { return job==null ? Four.read(port,log) : job.run(port,log); }
                    catch(NoIdentity timeout) { log.note(timeout.getMessage()); }
                    finally { out.disconnect(port); }
                }
            }
        }
        throw new IOException("Sem identificação. Feche outros apps MIDI e confira o modo normal da G1X.");
    }
}
