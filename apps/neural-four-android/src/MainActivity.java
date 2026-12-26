package io.github.fredericxs.neuralfour;

import android.app.Activity;
import android.app.AlertDialog;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.database.Cursor;
import java.io.*;
import java.util.zip.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import static android.view.ViewGroup.LayoutParams.*;

public final class MainActivity extends Activity {
    static final int BG=0xff101518, PANEL=0xff1b2327, TINT=0xff223934, MINT=0xff83edc3,
        FG=0xfff4f7f8, DIM=0xffb4c1c5, LINE=0xff344147, GOLD=0xffffbf87;
    Four.Result result;
    Cab cabinet;
    Nam capture;
    String namStatus="";
    String wavName="", wavStatus="";
    boolean writing, preparing, blocked, done;
    File saved;
    boolean busy,failed,installedOnly;
    String detail="Ligue a pedaleira em modo normal. Use o adaptador OTG e um cabo USB de dados.";
    String report="";
    TextView state, hint, stats, session;
    Button run, copy;
    LinearLayout catalogue, rows;
    int dp(int n) {return Math.round(n*getResources().getDisplayMetrics().density);}
    LinearLayout box(int orientation) {
        LinearLayout v=new LinearLayout(this);
        v.setOrientation(orientation);
        return v;
    }
    GradientDrawable shape(int color,int radius) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    <T extends View> T add(LinearLayout p,T v,int w,int h,int top,float weight) {
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(w,h,weight);
        lp.topMargin=dp(top);
        p.addView(v,lp); return v;
    }
    TextView label(LinearLayout p,String s,int size,int color,boolean bold,int gap) {
        TextView v=new TextView(this);
        v.setText(s); v.setTextColor(color); v.setTextSize(size);
        v.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        v.setLineSpacing(dp(2),1);
        return add(p,v,MATCH_PARENT,WRAP_CONTENT,gap,0);
    }
    Button button(LinearLayout p,String s,boolean primary,View.OnClickListener action) {
        Button b=new Button(this);
        b.setAllCaps(false); b.setText(s); b.setTextSize(16);
        b.setTextColor(primary?BG:MINT); b.setBackground(shape(primary?MINT:TINT,14));
        b.setOnClickListener(action);
        return add(p,b,MATCH_PARENT,dp(56),12,0);
    }
    void card(LinearLayout v) {
        int pad=dp(22); v.setPadding(pad,pad,pad,pad); v.setBackground(shape(PANEL,20));
    }
    private boolean managing,originals=true;
    private StockPanel originalsPanel;
    private Rack rack;
    private Library.Mode mode=Library.Mode.FAST;
    private String rackNote="";
    void modes() {
        Library.Mode[] all=Library.Mode.values();
        String[] choices=new String[all.length];
        for(int i=0;i<all.length;i++) choices[i]=all[i].title+"\n"+all[i].description;
        new AlertDialog.Builder(this).setTitle("Modo de conversão")
            .setSingleChoiceItems(choices,mode.ordinal(),(dialog,i)->{
                mode=all[i];
                getPreferences(0).edit().putString("mode",mode.name()).apply();
                dialog.dismiss(); layout();
            }).setNegativeButton("Cancelar",null).show();
    }
    void inventory() {
        if(busy || batch!=null || blocked) return;
        scan(new Install(new Rack.Job(),getNoBackupFilesDir()));
    }
    void option(LinearLayout list,String text,boolean checked,View.OnClickListener action) {
        CheckBox b=new CheckBox(this);
        b.setText(text); b.setChecked(checked); b.setTextSize(15); b.setTextColor(checked?MINT:FG);
        b.setMinHeight(dp(58)); b.setPadding(dp(6),dp(9),dp(6),dp(9));
        b.setBackground(shape(checked?TINT:BG,12));
        b.setOnClickListener(action); add(list,b,MATCH_PARENT,WRAP_CONTENT,7,0);
    }
    void toggle(Rack.Item it) {
        try {
            if(rack.changes.get(it.t)==it) rack.changes.remove(it.t);
            else rack.select(it);
            rackNote="";
        } catch(IOException e) { rackNote=e.getMessage(); }
        layout();
    }
    void panel(LinearLayout page,boolean wide) {
        LinearLayout body=add(page,box(wide?0:1),MATCH_PARENT,WRAP_CONTENT,18,0);
        LinearLayout summary=add(body,box(1),wide?0:MATCH_PARENT,WRAP_CONTENT,0,wide?1:0);
        card(summary);
        label(summary,"GERENCIADOR   /   USB OTG",12,MINT,true,0).setLetterSpacing(.09f);
        label(summary,"G1X FOUR",28,FG,true,6);
        if(rack==null) {
            add(summary,new Pedal(),MATCH_PARENT,dp(122),14,0);
            label(summary,"Conecte a Zoom para consultar os NAM e IR personalizados. Esta leitura não altera a pedaleira.",16,DIM,false,14);
            button(summary,"Ler efeitos da Zoom",true,v->inventory());
            return;
        }
        Four.Result r=rack.info;
        label(summary,r.installed+" efeitos instalados   •   "+r.effects.size()+" no catálogo",15,DIM,false,4);
        ProgressBar meter=add(summary,new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal),MATCH_PARENT,dp(14),15,0);
        meter.setMax(3087950); meter.setProgress(3087950-r.free);
        label(summary,r.free+" bytes livres",16,FG,true,6);
        if(!rackNote.isEmpty()) label(summary,rackNote,15,GOLD,true,14);
        if(!rack.changes.isEmpty()) {
            label(summary,"Alterações pendentes",19,FG,true,18);
            label(summary,rack.summary(),15,MINT,false,6);
            for(Install.Target t:rack.changes.keySet()) if(rack.installed.containsKey(t)) {
                button(summary,"Conferir uso nos patches",false,v->{
                    try { scan(new Install(new Rack.Job(rack,true),getNoBackupFilesDir())); }
                    catch(IOException ex) { rackNote=ex.getMessage(); layout(); }
                });
                break;
            }
            if(r.free>=rack.minimum()) button(summary,"Revisar alterações",true,v->review());
            else label(summary,"Precisa de "+rack.minimum()+" bytes livres antes de gravar. Aplique primeiro só as remoções.",15,GOLD,false,8);
            button(summary,"Limpar seleção",false,v->{rack.changes.clear();rackNote="";layout();});
        } else button(summary,"Atualizar leitura",false,v->inventory());
        label(summary,"VXTB3 e efeitos Zoom protegidos",16,FG,true,20);
        label(summary,"AMP e DRIVE usam 659 pesos. DRIVE 328 tem posições L1 a L4. A combinação com um AMP é experimental.",14,DIM,false,6);
        for(Install.Target t:rack.conflicts) label(summary,t.file+" • posição protegida",13,GOLD,false,8);
        add(body,new View(this),wide?dp(18):1,wide?1:dp(16),0,0);
        LinearLayout list=add(body,box(1),wide?0:MATCH_PARENT,WRAP_CONTENT,0,wide?1.2f:0);
        card(list);
        label(list,"Remover da Zoom",20,FG,true,0);
        label(list,rack.installed.isEmpty()?"Nenhum efeito removível.":"Marque apenas os efeitos que deseja retirar. Os patches salvos serão verificados antes da gravação.",14,DIM,false,6);
        for(Nam.Kind kind:new Nam.Kind[]{Nam.Kind.AMP,Nam.Kind.DRIVE,Nam.Kind.LIGHT,null}) {
            boolean header=false;
            for(Rack.Item it:rack.installed.values()) if(it.t.kind()==kind) {
                if(!header) label(list,kind==null?"CABINET":kind.toString(),13,MINT,true,14);
                header=true;
                option(list,it.title+"   •   "+it.pages()+" B\n"+it.hash.substring(0,10),rack.changes.containsKey(it.t),v->toggle(it));
            }
        }
        label(list,"Instalar da biblioteca",20,FG,true,20);
        java.util.List<Library.Entry> entries=library.entries();
        if(entries.isEmpty()) label(list,"Importe um arquivo em Capturas.",14,DIM,false,6);
        for(Nam.Kind kind:Nam.Kind.values()) {
            boolean header=false;
            for(Library.Entry entry:entries) {
                if(entry.nam.kind!=kind) continue;
                if(!header) label(list,kind.toString(),13,MINT,true,14);
                header=true;
                Rack.Item pending=null,installed=null;
                for(Rack.Item it:rack.installed.values()) if(entry.nam.hash.equals(it.weights)) installed=it;
                for(Rack.Item it:rack.changes.values()) if(entry.nam.hash.equals(it.weights)) pending=it;
                if(installed!=null) {
                    String status=installed.t.kind()==kind?" • já instalado":
                        " • remova a instalação anterior antes de trocar a categoria.";
                    label(list,installed.title+status,14,DIM,false,8);
                    continue;
                }
                final Rack.Item item=pending;
                option(list,(item==null?entry.nam.label:item.title)+"   •   "+entry.profile()+"\n"+entry.source,item!=null,v->{
                    if(item!=null) { toggle(item); return; }
                    try { rack.add(entry.nam); rackNote=""; }
                    catch(IOException e) { rackNote=e.getMessage(); }
                    layout();
                });
            }
        }
        label(list,"Gabinetes",20,FG,true,20);
        if(!rack.installed.containsKey(Install.Target.CAB) || !rack.installed.containsKey(Install.Target.LITE)) {
            label(list,"Importe um WAV mono para uma posição livre. Use o Lite com NAM.",14,DIM,false,6);
            for(Install.Target t:new Install.Target[]{Install.Target.CAB,Install.Target.LITE}) {
                if(rack.installed.containsKey(t) || rack.conflicts.contains(t)) continue;
                Rack.Item picked=rack.changes.get(t);
                if(picked!=null) {
                    option(list,picked.title+"   •   "+picked.hash.substring(0,10),true,v->toggle(picked));
                } else button(list,t==Install.Target.LITE?"WAV para IR Lite":"WAV para IR CAB",false,v->{
                    Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*");
                    picker.addCategory(Intent.CATEGORY_OPENABLE);
                    startActivityForResult(picker,t==Install.Target.LITE?85:84);
                });
            }
        } else label(list,"Os dois gabinetes estão instalados.",14,DIM,false,6);
        if(!rack.copies.isEmpty()) {
            label(list,"Reinstalar de uma cópia",20,FG,true,20);
            label(list,"Cópias internas verificadas. O efeito volta à posição original.",14,DIM,false,5);
            for(Rack.Item it:rack.copies)
                option(list,it.title+"   •   "+it.hash.substring(0,10),rack.changes.get(it.t)==it,v->toggle(it));
        }
    }
    void importIR(Uri uri,boolean lite) {
        if(rack==null || blocked) return;
        busy=true; preparing=true; layout();
        new Thread(()->{
            try(InputStream in=getContentResolver().openInputStream(uri);
                InputStream big=getAssets().open("cab.bin"); InputStream small=getAssets().open("lite.bin")) {
                byte[] template=Cab.bytes(big,Cab.LENGTH);
                Cab full=new Cab(Cab.bytes(in,10485760),template);
                Cab resolved=lite?new Cab(full.data(),template,Cab.bytes(small,Cab.LITE_BYTES)):full;
                Rack.Item item=rack.cabinet(resolved);
                runOnUiThread(()->{
                    if(isDestroyed()) return;
                    busy=false; preparing=false;
                    try { rack.select(item); rackNote=resolved.summary; }
                    catch(IOException e) { rackNote=e.getMessage(); }
                    layout();
                });
            } catch(Exception e) {
                runOnUiThread(()->{
                    if(isDestroyed()) return;
                    busy=false; preparing=false; rackNote="WAV recusado • "+e.getMessage(); layout();
                });
            }
        },"Four-IR").start();
    }
    void review() {
        if(busy || blocked || rack==null || batch!=null) return;
        final Rack.Job plan;
        try { plan=new Rack.Job(rack); }
        catch(IOException e) { rackNote=e.getMessage(); layout(); return; }
        confirmChanges(new Install(plan,getNoBackupFilesDir()),plan.removing.isEmpty());
    }
    void confirmChanges(Install job,boolean onlyAdd) {
        String consent=onlyAdd?"INSTALAR":"APLICAR";
        EditText text=new EditText(this); text.setSingleLine(true); text.setHint(consent);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Revisar alterações")
            .setMessage(job.description()+"\n\n"+(onlyAdd?"":"Não use os efeitos a remover no patch atual. ")
                +"Selecione um patch de fábrica, desligue AUTO SAVE e silencie a saída. "
                +"Uma interrupção na atualização do catálogo pode impedir a inicialização, sem recuperação garantida. "
                +"Mantenha o app aberto, o USB e a alimentação conectados.\n\nDigite "+consent+" para confirmar.")
            .setView(text).setNegativeButton("Cancelar",null).setPositiveButton("Aplicar",null).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!consent.equals(text.getText().toString().trim())) { text.setError("Digite "+consent); return; }
            d.dismiss(); scan(job);
        });
    }
    private Library library;
    private Library.Entry selected;
    private String exportKey;
    private boolean device,afterQuery;
    private BatchService.Batch batch;
    private TextView conversionInfo,conversionPct;
    private ProgressBar bar;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable watch=new Runnable() {
        @Override public void run() {
            if(batch==null || isDestroyed()) return;
            if(batch.finished) {
                String key=batch.last;
                namStatus=batch.summary;
                if(batch==BatchService.current) BatchService.current=null;
                batch=null;
                select(null);
                if(!key.isEmpty()) try { select(library.fetch(key)); }
                catch(IOException e) { namStatus=e.getMessage(); }
                layout();
            } else {
                if(bar!=null) {
                    bar.setProgress(batch.percent);
                    conversionPct.setText(batch.percent+"%");
                    conversionInfo.setText((batch.cancel?"Cancelando…":batch.stage)+"  •  "+
                        batch.index+" de "+batch.items.size()+"  •  "+batch.elapsed()+"\n"+batch.filename);
                }
                handler.postDelayed(this,400);
            }
        }
    };
    @Override protected void onResume() {
        super.onResume();
        handler.removeCallbacks(watch);
        if(batch!=null) handler.post(watch);
    }
    @Override protected void onPause() { handler.removeCallbacks(watch); super.onPause(); }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("export",exportKey);
        state.putString("selected",selected==null?null:selected.key);
        super.onSaveInstanceState(state);
    }
    private void select(Library.Entry e) {
        selected=e; capture=e==null?null:e.nam;
    }
    Button tab(LinearLayout p,String title,boolean here,View.OnClickListener click) {
        Button b=new Button(this); b.setText(title); b.setAllCaps(false); b.setTextSize(15);
        b.setTextColor(here?BG:MINT); b.setBackground(shape(here?MINT:TINT,13));
        b.setOnClickListener(click); b.setPadding(dp(6),0,dp(6),0);
        return add(p,b,0,dp(48),0,1);
    }
    void pickCaptures() {
        if(rack!=null && !rack.changes.isEmpty()) {
            Toast.makeText(this,"Conclua ou limpe a seleção em Efeitos antes de importar.",Toast.LENGTH_LONG).show();
            return;
        }
        Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*");
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        startActivityForResult(picker,82);
    }
    void queue(Intent data) {
        java.util.ArrayList<Uri> items=new java.util.ArrayList<>();
        ClipData all=data.getClipData();
        if(all!=null) {
            for(int i=0;i<all.getItemCount();i++) {
                Uri item=all.getItemAt(i).getUri();
                if(item!=null && "content".equals(item.getScheme()) && !items.contains(item)) items.add(item);
            }
        } else if(data.getData()!=null && "content".equals(data.getData().getScheme())) items.add(data.getData());
        if(items.isEmpty() || items.size()>8) {
            namStatus="Escolha de uma a oito capturas por vez."; layout(); return;
        }
        new AlertDialog.Builder(this).setTitle("Categoria das capturas")
            .setItems(new String[]{"Automática • AMP se faltar informação","AMP • Amplificador","DRIVE • 659 pesos","DRIVE 328 • Leve, para testar com AMP"},
                (d,i)->startImport(items,i==0?null:i==1?Nam.Kind.AMP:i==2?Nam.Kind.DRIVE:Nam.Kind.LIGHT))
            .setNegativeButton("Cancelar",null).show();
    }
    void startImport(java.util.ArrayList<Uri> items,Nam.Kind category) {
        select(null); done=false; namStatus=""; device=false;
        rack=null; rackNote="";
        batch=BatchService.start(this,items,mode,category);
        layout(); handler.removeCallbacks(watch); handler.post(watch);
    }
    void category(Nam.Kind kind) {
        if(selected==null || selected.nam.kind==kind || batch!=null || busy) return;
        if(rack!=null && !rack.changes.isEmpty()) {
            Toast.makeText(this,"Conclua ou limpe a seleção em Efeitos antes de mudar a categoria.",Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Library.Entry updated=selected.categorize(kind);
            library.save(updated);
            select(updated);
            namStatus="Categoria salva na biblioteca. A pedaleira permanece como estava.";
        } catch(IOException e) { namStatus=e.getMessage(); }
        layout();
    }
    void rename() {
        Library.Entry current=selected;
        EditText text=new EditText(this); text.setSingleLine(true);
        text.setText(current.nam.label); text.selectAll();
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Nome na pedaleira")
            .setMessage("Use até 5 letras ou números. O número da posição será incluído pelo app.")
            .setView(text).setNegativeButton("Cancelar",null).setPositiveButton("Salvar",null).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try {
                Library.Entry updated=current.rename(text.getText().toString().trim().toUpperCase(Locale.ROOT));
                library.save(updated); select(updated); d.dismiss(); layout();
            } catch(IOException e) { text.setError(e.getMessage()); }
        });
    }
    void exportCapture() {
        exportKey=selected.key;
        Intent out=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream");
        out.addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,selected.nam.label+".nam");
        startActivityForResult(out,83);
    }
    void writeExport(Uri uri) {
        try {
            Library.Entry e=library.fetch(exportKey);
            if(e==null) throw new IOException();
            byte[] content=e.export();
            if(!e.nam.hash.equals(ImportNam.parse(content,"AMP.nam").hash)) throw new IOException();
            try(OutputStream stream=getContentResolver().openOutputStream(uri,"wt")) { stream.write(content); }
            Toast.makeText(this,"Compact exportado",Toast.LENGTH_SHORT).show();
        } catch(Exception ex) { Toast.makeText(this,"Falha ao exportar",Toast.LENGTH_LONG).show(); }
    }
    void removeCapture() {
        Library.Entry e=selected;
        new AlertDialog.Builder(this).setTitle("Retirar "+e.nam.label+" da biblioteca?")
            .setMessage("Apaga apenas a conversão no tablet. O arquivo original e os efeitos na Zoom permanecem intactos.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Retirar",(d,b)->{
                namStatus=library.remove(e)?"Conversão removida da biblioteca.":"Não foi possível remover.";
                select(null); layout();
            }).show();
    }
    void copyConversion() {
        String summary="Neural Four 0.9.0 • Android "+Build.VERSION.RELEASE+" • "+Build.MODEL+"\n"+namStatus;
        if(selected!=null) summary+="\n"+selected.nam.kind+" • "+selected.nam.label+" • "+selected.rate+" Hz → 44100 Hz\n"
            +selected.profile()+" • "+selected.metrics()+"\nSHA256 pesos "+selected.nam.hash;
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Neural Four",summary));
        Toast.makeText(this,"Resultado copiado",Toast.LENGTH_SHORT).show();
    }
    void studio(LinearLayout page,boolean wide) {
        java.util.List<Library.Entry> items=library.entries();
        LinearLayout body=add(page,box(wide?0:1),MATCH_PARENT,WRAP_CONTENT,20,0);
        LinearLayout detailBox=box(1),shelf=box(1);
        if(wide) {
            add(body,shelf,0,WRAP_CONTENT,0,1);
            add(body,new View(this),dp(18),1,0,0);
            add(body,detailBox,0,WRAP_CONTENT,0,1.32f);
        } else {
            add(body,detailBox,MATCH_PARENT,WRAP_CONTENT,0,0);
            add(body,shelf,MATCH_PARENT,WRAP_CONTENT,16,0);
        }
        card(shelf); card(detailBox);
        label(shelf,"Biblioteca  ·  "+items.size(),21,FG,true,0);
        if(batch==null) {
            if(wide || selected!=null) button(shelf,"Modo • "+mode.title+"  ▾",false,v->modes());
            label(shelf,"Sinal de "+mode.description,14,DIM,false,6);
            if(wide || selected!=null) button(shelf,"＋  Importar .nam",true,v->pickCaptures());
        }
        if(items.isEmpty()) label(shelf,"Suas capturas prontas ficam aqui. Você pode reutilizá-las sem repetir a conversão.",15,DIM,false,16);
        for(Library.Entry e:items) {
            boolean chosen=selected!=null && selected.key.equals(e.key);
            LinearLayout row=add(shelf,box(1),MATCH_PARENT,WRAP_CONTENT,10,0);
            row.setPadding(dp(15),dp(12),dp(15),dp(12)); row.setBackground(shape(chosen?TINT:BG,14));
            label(row,e.nam.kind+"  ·  "+e.nam.label+"   •   "+e.profile()+(chosen?"     ✓":""),17,chosen?MINT:FG,true,0);
            TextView name=label(row,e.source,13,DIM,false,3);
            name.setMaxLines(2); name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if(batch==null) row.setOnClickListener(v->{select(e); namStatus=""; layout();});
        }
        LinearLayout d=detailBox;
        if(batch!=null) {
            label(d,"CONVERSÃO LOCAL   /   "+batch.mode.title,12,MINT,true,0).setLetterSpacing(.12f);
            conversionPct=label(d,batch.percent+"%",39,FG,true,14);
            bar=add(d,new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal),MATCH_PARENT,dp(14),8,0);
            bar.setMax(100); bar.setProgress(batch.percent);
            conversionInfo=label(d,batch.stage,17,FG,true,10);
            label(d,"O treino pode levar vários minutos e aquecer o tablet. Você pode deixar a Zoom desconectada.",14,DIM,false,16);
            button(d,"Cancelar fila",false,v->{batch.cancel=true; v.setEnabled(false);});
            return;
        }
        if(!namStatus.isEmpty()) {
            TextView msg=label(d,namStatus,14,selected!=null?MINT:GOLD,true,0);
            msg.setTextIsSelectable(true);
        }
        if(selected==null) {
            label(d,items.isEmpty()?"Do arquivo à pedaleira":"Selecione uma captura",24,FG,true,8);
            label(d,"01    Abra o .nam original",17,MINT,true,24);
            label(d,"Escolha até oito arquivos de 44,1 ou 48 kHz. Bancos Compact de um modelo também são aceitos.",15,DIM,false,4);
            label(d,"02    Acompanhe a conversão",17,MINT,true,20);
            label(d,"O tablet prepara e confere o Compact. Uma captura já compatível entra direto na biblioteca.",15,DIM,false,4);
            label(d,"03    Instale via USB OTG",17,MINT,true,20);
            label(d,"Escolha AMP, DRIVE ou DRIVE 328. Confira a posição antes de gravar.",15,DIM,false,4);
            if(!namStatus.isEmpty()) button(d,"Copiar resultado",false,v->copyConversion());
            if(!wide) {
                button(d,"Modo • "+mode.title+"  ▾",false,v->modes());
                button(d,"Importar .nam",true,v->pickCaptures());
            }
            return;
        }
        Library.Entry entry=selected;
        label(d,entry.nam.kind+"    /    COMPACT    /    "+entry.profile(),12,MINT,true,15).setLetterSpacing(.13f);
        label(d,entry.nam.label,34,FG,true,2);
        label(d,entry.source,14,DIM,false,0);
        boolean light=entry.nam.kind==Nam.Kind.LIGHT;
        if(light) {
            label(d,"DRIVE 328  →  AMP",17,MINT,true,16);
            label(d,"Carga declarada 90 + 150 = 240 • experimental",14,FG,false,5);
            label(d,"Teste o drive sozinho primeiro. Depois, use apenas um AMP e deixe os outros três blocos vazios. Pode ocorrer PROCESS OVERFLOW.",14,GOLD,false,8);
        } else {
            label(d,"Categoria na Zoom",15,FG,true,16);
            LinearLayout types=add(d,box(0),MATCH_PARENT,WRAP_CONTENT,8,0);
            tab(types,"AMP",entry.nam.kind==Nam.Kind.AMP,v->category(Nam.Kind.AMP));
            add(types,new View(this),dp(8),1,0,0);
            tab(types,"DRIVE",entry.nam.kind==Nam.Kind.DRIVE,v->category(Nam.Kind.DRIVE));
            label(d,"Para testar dois NAM, importe o .nam original do pedal e escolha DRIVE 328. A versão de 659 pesos continua na biblioteca.",14,DIM,false,8);
        }
        LinearLayout actions=add(d,box(0),MATCH_PARENT,WRAP_CONTENT,16,0);
        tab(actions,"Renomear",false,v->rename());
        add(actions,new View(this),dp(8),1,0,0);
        tab(actions,"Exportar .nam",false,v->exportCapture());
        LinearLayout info=add(d,box(1),MATCH_PARENT,WRAP_CONTENT,18,0);
        info.setPadding(dp(16),dp(15),dp(16),dp(15)); info.setBackground(shape(BG,14));
        label(info,entry.esr<0?"Importação direta":"Conversão aprovada",16,MINT,true,0);
        label(info,entry.metrics(),15,FG,true,6);
        if(entry.esr>=0) label(info,"Teste sintético de 9 s  •  ESR ≤ 5%  •  Correlação ≥ 0,95",13,DIM,false,6);
        label(info,(entry.rate==48000?"48 → ":"")+"44,1 kHz  •  "+(entry.nam.kind.bytes()/4)+" pesos  •  "+entry.nam.hash.substring(0,10),13,DIM,false,6);
        label(d,"Zoom G1X FOUR",20,FG,true,20);
        if(result==null) {
            label(d,"Conecte a pedaleira por OTG. A consulta é somente leitura.",15,DIM,false,5);
            button(d,"Consultar pedaleira",true,v->{afterQuery=true; scan(null);});
        } else if(!result.nam || result.free<entry.nam.kind.minimum()) {
            label(d,"A instalação exige o VXTB3 e "+entry.nam.kind.minimum()+" bytes livres.",15,GOLD,false,8);
        } else {
            int slot=Install.available(result,entry.nam.kind);
            if(slot==0) label(d,"As quatro posições de "+entry.nam.kind+" estão ocupadas.",14,GOLD,false,8);
            else {
                label(d,entry.nam.kind+"  •  "+entry.nam.kind.prefix+slot+" "+entry.nam.label+"    /    "+Math.round(result.free/1024f)+" KiB livres",15,DIM,false,6);
                button(d,"Revisar instalação",true,v->confirmNam(slot));
            }
        }
        button(d,"Copiar resultado",false,v->copyConversion());
        button(d,"Retirar da biblioteca",false,v->removeCapture());
    }
    @Override public void onCreate(Bundle b) {super.onCreate(b);
        try(InputStream in=getAssets().open("drive328.bin")) { Nam.loadLight(in); }
        catch(IOException e) { namStatus="DRIVE 328 indisponível • "+e.getMessage(); }
        originalsPanel=new StockPanel(this);
        library=new Library(getNoBackupFilesDir());
        mode=Library.Mode.valueOf(getPreferences(0).getString("mode","FAST"));
        batch=BatchService.current;
        if(b!=null) exportKey=b.getString("export");
        if(batch==null) {
            if(b!=null && b.getString("selected")!=null) {
                try { select(library.fetch(b.getString("selected"))); } catch(IOException ignored) {}
            } else {
                java.util.List<Library.Entry> existing=library.entries();
                if(!existing.isEmpty()) select(existing.get(0));
            }
        }
        File[] dirs=getNoBackupFilesDir().listFiles((dir,name)->name.startsWith("IR-") || name.startsWith("NAM-") || name.startsWith("FX-") || name.startsWith("ZOOM-"));
        if(dirs!=null) for(File d:dirs)
            if(Install.backupTarget(d)!=null && (saved==null || saved.lastModified()<d.lastModified())) saved=d;
        layout();}
    @Override public void onConfigurationChanged(Configuration c) {super.onConfigurationChanged(c); layout();}
    void layout() {
        boolean wide=getResources().getConfiguration().screenWidthDp>=840;
        int margin=dp(wide?32:18);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(BG); scroll.setFillViewport(true);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout page=box(1);
        scroll.addView(page,new ScrollView.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        page.setPadding(margin,dp(22),margin,dp(32));
        LinearLayout top=add(page,box(0),MATCH_PARENT,WRAP_CONTENT,0,0);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo=new ImageView(this); logo.setImageResource(R.drawable.ic_launcher);
        add(top,logo,dp(40),dp(40),0,0);
        TextView brand=label(top,"   Neural Four",21,FG,true,0);
        brand.setLayoutParams(new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        TextView badge=label(top,writing?"GRAVANDO":batch!=null?"CONVERTENDO":result!=null?"G1X FOUR  •  USB":"0.9.0",11,writing?GOLD:MINT,true,0);
        badge.setLayoutParams(new LinearLayout.LayoutParams(WRAP_CONTENT,WRAP_CONTENT));
        badge.setLetterSpacing(.10f); badge.setBackground(shape(TINT,20));
        badge.setPadding(dp(13),dp(8),dp(13),dp(8));
        if(!busy && !blocked && batch==null) {
            LinearLayout tabs=add(page,box(0),MATCH_PARENT,WRAP_CONTENT,18,0);
            tab(tabs,"Capturas",!device && !managing,v->{managing=false; device=false; layout();});
            add(tabs,new View(this),dp(8),1,0,0);
            tab(tabs,"Efeitos",managing,v->{managing=true; device=false; layout();});
            add(tabs,new View(this),dp(10),1,0,0);
            tab(tabs,"Zoom e IR",device,v->{managing=false; device=true; layout();});
        }
        if(managing && !busy && !blocked && batch==null) {
            LinearLayout modes=add(page,box(0),MATCH_PARENT,WRAP_CONTENT,12,0);
            tab(modes,"Originais Zoom",originals,v->{ originals=true; layout(); });
            add(modes,new View(this),dp(8),1,0,0);
            tab(modes,"NAM e IR",!originals,v->{ originals=false; layout(); });
            if(originals) originalsPanel.show(page,wide); else panel(page,wide);
            setContentView(scroll); return;
        }
        if(!device && !busy && !blocked) {
            studio(page,wide);
            label(page,"Neural Four  0.9.0     /     NAM Core  •  G1X FOUR 2.00",12,DIM,false,18);
            setContentView(scroll); return;
        }
        LinearLayout body=add(page,box(wide?0:1),MATCH_PARENT,WRAP_CONTENT,20,0);
        LinearLayout left=add(body,box(1),wide?0:MATCH_PARENT,WRAP_CONTENT,0,wide?1:0);
        card(left);
        label(left,"USB MIDI    /    OTG",12,MINT,true,0).setLetterSpacing(.13f);
        label(left,"G1X FOUR",34,FG,true,7);
        add(left,new Pedal(),MATCH_PARENT,dp(122),12,0);
        state=label(left,"",20,FG,true,14);
        hint=label(left,"",15,DIM,false,6);
        run=button(left,"Consultar pedaleira",true,v->scan(null));
        copy=button(left,"Copiar relatório",false,v->{
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Neural Four",report));
            Toast.makeText(this,"Relatório copiado",Toast.LENGTH_SHORT).show();
        });
        session=label(left,"",13,DIM,false,16);
        add(body,new View(this),wide?dp(20):1,wide?1:dp(18),0,0);
        LinearLayout right=add(body,box(1),wide?0:MATCH_PARENT,WRAP_CONTENT,0,wide?1.2f:0);
        card(right);
        boolean useLite=result!=null && result.cab;
        label(right,useLite?"IR Lite":"IR CAB",23,FG,true,0);
        label(right,useLite?"CABINET  •  Para usar com um NAM":"Gabinete independente  •  WAV mono",15,MINT,true,4);
        if(useLite && result.lite) {
            label(right,"Use um único NAM → IR Lite. Deixe IR CAB e outros efeitos fora do patch.",16,FG,true,8);
        }
        if(!busy && (!useLite || !result.lite) && !wavStatus.isEmpty()) label(right,wavStatus,15,cabinet!=null?FG:GOLD,false,10);
        if(!busy && !blocked && useLite && !result.lite && cabinet!=null && cabinet.lite()) {
            label(right,"Adiciona uma opção curta. O IR CAB original permanece disponível.",14,DIM,false,8);
            if(result.free>=Install.MINIMUM)
                button(right,"Revisar instalação do IR Lite",true,v->confirmInstall());
            else label(right,"São necessários 28.630 bytes livres.",14,GOLD,false,8);
        }
        if(!busy && !blocked && !useLite) {
            button(right,cabinet==null?"Escolher WAV":"Trocar WAV",false,v->{
                Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT);
                picker.addCategory(Intent.CATEGORY_OPENABLE);
                picker.setType("*/*");
                startActivityForResult(picker,80);
            });
            if(cabinet!=null && !cabinet.lite()) {
                if(result==null) label(right,"Consulte a pedaleira para verificar o catálogo.",14,DIM,false,10);
                else if(result.nam && result.free>=Install.MINIMUM)
                    button(right,"Revisar instalação do IR",true,v->confirmInstall());
                else label(right,"Exige NAM VXTB3 e 28.630 bytes livres.",14,GOLD,false,10);
            }
        }
        if(saved!=null && !busy) button(right,"Exportar cópia da instalação",false,v->{
            Intent export=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip");
            export.addCategory(Intent.CATEGORY_OPENABLE);
            export.putExtra(Intent.EXTRA_TITLE,saved.getName()+".zip");
            startActivityForResult(export,81);
        });
        add(right,new View(this),MATCH_PARENT,dp(18),0,0);
        label(right,"Catálogo de efeitos",23,FG,true,0);
        stats=label(right,"",16,DIM,false,8);
        catalogue=add(right,box(1),MATCH_PARENT,WRAP_CONTENT,12,0);
        label(page,"Neural Four  0.9.0     /     Teste local para firmware 2.00",12,DIM,false,18);
        setContentView(scroll); refresh();
    }
    class Pedal extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Pedal(){ super(MainActivity.this); }
        void rect(Canvas c,int color,int l,int t,int r,int b,int radius) {
            p.setColor(color); c.drawRoundRect(l,t,r,b,radius,radius,p);
        }
        void dot(Canvas c,int color,int x,int y,int radius) {
            p.setColor(color); c.drawCircle(x,y,radius,p);
        }
        @Override protected void onDraw(Canvas c) {
            float scale=Math.min(getWidth()/304f,getHeight()/122f);
            c.translate((getWidth()-304*scale)/2,0); c.scale(scale,scale);
            rect(c,0xff0e1518,2,5,302,122,12); rect(c,LINE,2,1,302,116,12);
            rect(c,0xff242e32,6,5,298,112,10);
            rect(c,BG,13,12,215,54,6);
            rect(c,result==null?0xff92a9a5:MINT,20,19,92,47,3);
            for(int i=0;i<15;i++) {
                int h=(int)(3+Math.abs(Math.sin(i*.85))*7);
                rect(c,TINT,26+i*4,33-h,28+i*4,33+h,1);
            }
            for(int i=0;i<4;i++) {
                int x=112+28*i;
                dot(c,LINE,x,33,12); dot(c,PANEL,x,33,10); rect(c,FG,x-1,23,x+1,29,1);
            }
            for(int i=0;i<5;i++) {
                int x=16+i*40;
                rect(c,BG,x,61,x+35,73,2);
                rect(c,(result!=null && i<2)?MINT:DIM,x+13,65,x+22,68,1);
            }
            for(int i=0;i<2;i++) {
                int x=14+i*103;
                rect(c,BG,x,80,x+97,108,5); rect(c,LINE,x+4,82,x+93,103,4);
                for(int j=0;j<3;j++)rect(c,PANEL,x+19,87+j*5,x+78,89+j*5,1);
            }
            rect(c,BG,224,8,291,110,6);
            for(int i=0;i<12;i++) rect(c,LINE,230,13+i*8,285,18+i*8,2);
        }
    }
    void refresh() {
        boolean ok=result!=null;
        state.setText(blocked?"Mantenha USB e alimentação":writing?"Aplicando alterações…":preparing?"Preparando arquivo…":busy?"Consultando…":failed?"Operação interrompida":done?"Alterações conferidas":ok?"Leitura concluída":"Pronto para conectar");
        state.setTextColor(failed?GOLD:ok?MINT:FG);
        hint.setText(detail);
        run.setText(busy?"Aguarde…":ok?"Atualizar leitura":"Consultar pedaleira");
        run.setEnabled(!busy && !blocked); run.setAlpha(busy || blocked?.5f:1);
        copy.setVisibility(!busy && !report.isEmpty()?View.VISIBLE:View.GONE);
        session.setText(report); session.setVisibility(report.isEmpty()?View.GONE:View.VISIBLE);
        session.setTextIsSelectable(true);
        catalogue.removeAllViews();
        if(!ok) {
            stats.setText("A consulta mostra o firmware, o espaço livre e os arquivos de efeito registrados.");
            label(catalogue,"01     Identificar a Zoom",16,FG,true,10);
            label(catalogue,"02     Consultar a memória",16,FG,true,20);
            label(catalogue,"03     Verificar o catálogo",16,FG,true,20);
            label(catalogue,"Você pode abrir o arquivo sem USB. A gravação exige confirmação separada.",14,DIM,false,28);
            return;
        }
        stats.setText(result.installed+" instalados de "+result.effects.size()+" no catálogo");
        CheckBox filter=new CheckBox(this); filter.setText("Apenas instalados"); filter.setTextColor(FG);
        filter.setChecked(installedOnly); add(catalogue,filter,MATCH_PARENT,dp(48),0,0);
        rows=add(catalogue,box(1),MATCH_PARENT,WRAP_CONTENT,0,0);
        filter.setOnCheckedChangeListener((b,on)->{installedOnly=on; renderRows();});
        renderRows();
    }
    void renderRows() {
        rows.removeAllViews();
        int last=-1;
        String[] groups={"","Dinâmica","Filtro","Drive","AMP","CABINET","Modulação","SFX","Delay","Reverb","","Pedal"};
        for(Four.Effect e:result.effects) {
            if(installedOnly && !e.installed) continue;
            if(last!=e.group) {
                last=e.group;
                String g=last<groups.length?groups[last]:"";
                label(rows,g.isEmpty()?"Grupo "+last:g,15,MINT,true,18);
            }
            label(rows,e.title()+"   ·   "+e.version,15,e.installed?FG:DIM,true,12);
            label(rows,e.installed?"Instalado":"Fora da memória",12,e.installed?MINT:DIM,false,0);
        }
    }
    void update(String message) {
        runOnUiThread(()->{
            if(isDestroyed()) return;
            report+="\n"+message;
            session.setVisibility(View.VISIBLE); session.setText(report); hint.setText(message);
        });
    }
    @Override public void onBackPressed() {
        if(batch!=null) { moveTaskToBack(true); return; }
        if(!busy && !blocked) {
            if(device || managing) {managing=false; device=false; layout();} else super.onBackPressed();
        }
    }
    @Override protected void onActivityResult(int request,int code,Intent data) {
        super.onActivityResult(request,code,data);
        if(code!=RESULT_OK || data==null || busy || batch!=null) return;
        if(request==82 && !blocked) { queue(data); return; }
        if(data.getData()==null) return;
        Uri uri=data.getData();
        if(!"content".equals(uri.getScheme())) return;
        if((request==84 || request==85) && !blocked) { importIR(uri,request==85); return; }
        if(request==83 && exportKey!=null) { writeExport(uri); return; }
        if(request==81 && saved!=null) {
            try(ZipOutputStream zip=new ZipOutputStream(getContentResolver().openOutputStream(uri))) {
                java.util.ArrayList<String> names=new java.util.ArrayList<>();
                names.add("FLST_SEQ.ZT2"); names.add("previsto.bin");
                for(Install.Target t:Install.Target.values())
                    if(t!=Install.Target.INDEX && new File(saved,t.file).isFile()) names.add(t.file);
                if(saved.getName().startsWith("ZOOM-"))
                    for(Stock.Item item:Stock.catalog(getAssets().open("stock.tsv")))
                        if(new File(saved,item.file).isFile()) names.add(item.file);
                for(String name:names) {
                    zip.putNextEntry(new ZipEntry(name));
                    try(InputStream in=new FileInputStream(new File(saved,name))) {
                        zip.write(Cab.bytes(in,65536));
                    }
                    zip.closeEntry();
                }
            } catch(Exception e) {
                Toast.makeText(this,"Não foi possível exportar a cópia",Toast.LENGTH_LONG).show();
                return;
            }
            Toast.makeText(this,"Cópia exportada",Toast.LENGTH_SHORT).show();
        }
        if(request!=80 || blocked) return;
        busy=true; preparing=true; cabinet=null; wavName="IR selecionado"; wavStatus="Lendo o arquivo…";
        layout();
        new Thread(()->{
            try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
                if(c!=null && c.moveToFirst() && c.getString(0)!=null) wavName=c.getString(0);
            } catch(Exception ignored) {}
            try(InputStream in=getContentResolver().openInputStream(uri);
                InputStream template=getAssets().open("cab.bin")) {
                Cab ir=new Cab(Cab.bytes(in,10485760),Cab.bytes(template,Cab.LENGTH));
                runOnUiThread(()->ready(ir,wavName+"\n"+ir.summary));
            } catch(Exception e) {
                runOnUiThread(()->ready(null,"WAV recusado • "+e.getMessage()));
            }
        },"Four-WAV").start();
    }
    void ready(Cab c,String text) {
        if(isDestroyed()) return;
        busy=false; preparing=false; cabinet=c; wavStatus=text;
        layout();
    }
    void confirmNam(int slot) {
        if(busy || blocked || batch!=null || result==null || capture==null || Install.available(result,capture.kind)!=slot) return;
        EditText phrase=new EditText(this);
        phrase.setSingleLine(true);
        phrase.setHint("INSTALAR NAM");
        Install job=new Install(capture,slot,result.hash,getNoBackupFilesDir());
        AlertDialog dialog=new AlertDialog.Builder(this)
            .setTitle("Adicionar "+job.title())
            .setMessage("Compact • "+capture.kind.length()+" bytes • "+capture.hash.substring(0,12)+"\n\n"
                +"Adiciona um NAM ao catálogo sem substituir os anteriores. Teste o novo efeito sozinho primeiro. "
                +(capture.kind==Nam.Kind.LIGHT?"A carga de 90 é estimada. O par com AMP ainda pode causar sobrecarga. ":"")
                +"Esta instalação é experimental. Uma falha pode impedir a inicialização, sem recuperação garantida.\n\n"
                +"Use um patch original, AUTO SAVE desligado, volume baixo e alimentação estável. "
                +"Não feche o app nem desconecte o USB.\n\nDigite INSTALAR NAM para autorizar.")
            .setView(phrase).setNegativeButton("Cancelar",null).setPositiveButton("Instalar",null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!"INSTALAR NAM".equals(phrase.getText().toString().trim())) {
                phrase.setError("Digite INSTALAR NAM ou cancele."); return;
            }
            dialog.dismiss();
            scan(job);
        });
    }
    void confirmInstall() {
        if(busy || blocked || result==null || cabinet==null || result.lite || cabinet.lite()!=result.cab) return;
        EditText phrase=new EditText(this);
        phrase.setSingleLine(true);
        String consent=cabinet.lite()?"INSTALAR LITE":"INSTALAR IR";
        phrase.setHint(consent);
        AlertDialog dialog=new AlertDialog.Builder(this)
            .setTitle("Instalação experimental")
            .setMessage(wavName+"\n"+cabinet.name()+" • "+cabinet.data().length+" bytes\n\n"
                +(cabinet.lite()?"Adiciona IR Lite e mantém IR CAB. ":"Grava o gabinete. ")
                +"Substitui o índice de efeitos. "
                +"Uma falha pode impedir a inicialização, sem recuperação garantida. O áudio do IR ainda não foi validado.\n\n"
                +"Use alimentação estável, volume baixo e um patch original com AUTO SAVE desligado. "
                +"Não feche o app nem desconecte o USB.\n\nDigite "+consent+" para autorizar.")
            .setView(phrase).setNegativeButton("Cancelar",null).setPositiveButton("Instalar",null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!consent.equals(phrase.getText().toString().trim())) {
                phrase.setError("Digite "+consent+" ou cancele."); return;
            }
            if(busy || blocked || result==null || cabinet==null) return;
            dialog.dismiss();
            scan(new Install(cabinet,result.hash,getNoBackupFilesDir()));
        });
    }
    void scan(Install job) {
        if(busy || blocked || batch!=null) return;
        originalsPanel.stock=null; originalsPanel.note="";
        device=true; managing=false; rack=null; rackNote="";
        if(job==null && cabinet!=null && cabinet.lite()) {
            cabinet=null; wavStatus=""; wavName="";
        }
        busy=true; writing=job!=null && !job.query(); failed=false; done=false; result=null;
        detail="Mantenha o app aberto e o USB conectado.";
        report="Neural Four 0.9.0 • Android "+Build.VERSION.RELEASE+" • "+Build.MODEL;
        if(job!=null) report+="\n"+job.description();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        layout();
        new Thread(()->{
            try {
                Four.Result r=new UsbMidi(getApplicationContext(),this::update).scan(job);
                Cab derived=null;
                if(job==null && r.sourceCab!=null) {
                    try(InputStream full=getAssets().open("cab.bin"); InputStream lite=getAssets().open("lite.bin")) {
                        derived=new Cab(r.sourceCab,Cab.bytes(full,Cab.LENGTH),Cab.bytes(lite,Cab.LITE_BYTES));
                    }
                }
                final Cab prepared=derived;
                runOnUiThread(()->{
                    if(job==null && r.cab) {
                        cabinet=prepared;
                        wavName="Origem • IR CAB instalado";
                        wavStatus=prepared==null?"":prepared.summary;
                    }
                    String status=job==null?"":job.stock!=null?(job.query()?"LEITURA CONFERIDA\n":"ORIGINAIS CONFERIDOS\n"):job.manager!=null?(job.manager.query()?"":"ALTERAÇÕES CONFERIDAS • VXTB3 preservado\n"):job.slot>0?"NAM INSTALADO • "+job.title()+" • módulos anteriores conferidos\n":cabinet.lite()?"IR LITE INSTALADO • VXTB3 e IR CAB intactos\n":
                        "IR INSTALADO • VXTB3 intacto\n";
                    finishRead(r,status+r.report()+(prepared==null?"":"\nIR Lite preparado • "+prepared.summary),job);
                });
            } catch(Exception e) {
                String what=e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();
                String note=job==null?"":!job.started?"Nenhuma gravação iniciada. ":
                    "Não desligue, não desconecte nem repita. "+
                    (job.indexStarted?"Houve gravação do índice. ":"O índice foi preservado. ");
                runOnUiThread(()->finishRead(null,note+what,job));
            }
        },"Four-USB").start();
    }
    void finishRead(Four.Result r,String message,Install job) {
        if(isDestroyed()) return;
        blocked=job!=null && job.started && r==null;
        if(!blocked) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if(job!=null && job.backup!=null) saved=job.backup;
        busy=false; writing=false; done=job!=null && r!=null && !job.query(); result=r; failed=r==null;
        if(job!=null && job.stock!=null && r!=null) {
            originalsPanel.finish(job.stock,done); device=false; managing=true; originals=true;
        }
        if(job!=null && job.manager!=null && r!=null) {
            originals=false;
            rack=job.manager.result; device=false; managing=true;
            rackNote=done?"Alterações conferidas • VXTB3 preservado":
                job.manager.preview?"50 patches verificados • sem referência aos efeitos marcados. Nada gravado.":"";
            if(done) { cabinet=null; wavStatus=""; }
        }
        if(done && job.slot>0) {
            namStatus=job.title()+" instalado. Teste o novo efeito sozinho primeiro.";
            select(null);
        }
        if(afterQuery && r!=null && job==null && selected!=null) device=false;
        afterQuery=false;
        report+="\n"+message;
        detail=failed?message:"Firmware 2.00  •  "+Math.round(r.free/1024f)+" KiB livres\nNAM "+(r.nam?"registrado":"ausente")+"  •  IR CAB "+(r.cab?"registrado":"ausente")+(r.lite?"  •  IR Lite registrado":"");
        layout();
    }
}
