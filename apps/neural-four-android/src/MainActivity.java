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
    @Override public void onCreate(Bundle b) {super.onCreate(b);
        File[] dirs=getNoBackupFilesDir().listFiles((dir,name)->name.startsWith("IR-") || name.startsWith("NAM-"));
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
        TextView badge=label(top,writing?"GRAVANDO":"NAM + IR",11,writing?GOLD:MINT,true,0);
        badge.setLayoutParams(new LinearLayout.LayoutParams(WRAP_CONTENT,WRAP_CONTENT));
        badge.setLetterSpacing(.10f); badge.setBackground(shape(TINT,20));
        badge.setPadding(dp(13),dp(8),dp(13),dp(8));
        LinearLayout body=add(page,box(wide?0:1),MATCH_PARENT,WRAP_CONTENT,26,0);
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
        label(right,"Amplificadores NAM",23,FG,true,0);
        label(right,"AMP  •  Compact 44,1 kHz",15,MINT,true,4);
        if(!busy && !blocked) {
            label(right,"Escolha um .nam Compact ou um N2ZBANK.ZD2 de um modelo. Capturas originais de 48 kHz exigem conversão prévia.",14,DIM,false,8);
            button(right,capture==null?"Escolher captura":"Trocar captura",false,v->{
                Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*");
                picker.addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(picker,82);
            });
            if(!namStatus.isEmpty()) label(right,namStatus,15,capture==null && !done?GOLD:FG,true,10);
            if(capture!=null) {
                if(result==null) label(right,"Consulte a pedaleira para verificar o catálogo.",14,DIM,false,8);
                else if(!result.nam || result.free<Install.AMP_MIN)
                    label(right,"Exige o VXTB3 e 36.810 bytes livres.",14,GOLD,false,8);
                else {
                    int slot=Install.available(result);
                    if(slot==0) label(right,"As quatro posições adicionais estão ocupadas.",14,GOLD,false,8);
                    else button(right,"Revisar instalação de N"+slot+" "+capture.label,true,v->confirmAmp(slot));
                }
            }
        }
        add(right,new View(this),MATCH_PARENT,dp(22),0,0);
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
        label(page,"Neural Four  0.4.0     /     Teste local para firmware 2.00",12,DIM,false,18);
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
        state.setText(blocked?"Mantenha USB e alimentação":writing?"Instalando efeito…":preparing?"Preparando arquivo…":busy?"Consultando…":failed?"Operação interrompida":done?"Efeito instalado":ok?"Leitura concluída":"Pronto para conectar");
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
        if(!busy && !blocked) super.onBackPressed();
    }
    @Override protected void onActivityResult(int request,int code,Intent data) {
        super.onActivityResult(request,code,data);
        if(code!=RESULT_OK || data==null || data.getData()==null || busy) return;
        Uri uri=data.getData();
        if(!"content".equals(uri.getScheme())) return;
        if(request==81 && saved!=null) {
            try(ZipOutputStream zip=new ZipOutputStream(getContentResolver().openOutputStream(uri))) {
                String target=Install.backupTarget(saved);
                for(String name:new String[]{"FLST_SEQ.ZT2","previsto.bin",target}) {
                    zip.putNextEntry(new ZipEntry(name));
                    try(InputStream in=new FileInputStream(new File(saved,name))) {
                        zip.write(Cab.bytes(in,20000));
                    }
                    zip.closeEntry();
                }
            } catch(Exception e) {
                Toast.makeText(this,"Não foi possível exportar a cópia",Toast.LENGTH_LONG).show();
                return;
            }
            Toast.makeText(this,"Cópia exportada",Toast.LENGTH_SHORT).show();
        }
        if(request==82 && !blocked) {
            busy=true; preparing=true; capture=null; namStatus=""; done=false;
            layout();
            new Thread(()->{
                String name="AMP";
                try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
                    if(c!=null && c.moveToFirst() && c.getString(0)!=null) name=c.getString(0);
                } catch(Exception ignored) {}
                try(InputStream in=getContentResolver().openInputStream(uri)) {
                    Nam n=ImportNam.parse(Cab.bytes(in,4194304),name);
                    runOnUiThread(()->namReady(n,n.label+"  •  659 pesos  •  "+n.hash.substring(0,12)));
                } catch(Exception e) {
                    runOnUiThread(()->namReady(null,"Arquivo recusado • "+e.getMessage()));
                }
            },"Four-NAM").start();
            return;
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
    void namReady(Nam n,String message) {
        if(isDestroyed()) return;
        busy=false; preparing=false; capture=n; namStatus=message;
        layout();
    }
    void confirmAmp(int slot) {
        if(busy || blocked || result==null || capture==null || Install.available(result)!=slot) return;
        EditText phrase=new EditText(this);
        phrase.setSingleLine(true);
        phrase.setHint("INSTALAR NAM");
        Install job=new Install(capture,slot,result.hash,getNoBackupFilesDir());
        AlertDialog dialog=new AlertDialog.Builder(this)
            .setTitle("Adicionar "+job.title()+" em AMP")
            .setMessage("Compact • 18.560 bytes • "+capture.hash.substring(0,12)+"\n\n"
                +"Adiciona outro amplificador e atualiza o catálogo. Mantém o VXTB3 e os gabinetes. "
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
        if(busy || blocked) return;
        if(job==null && cabinet!=null && cabinet.lite()) {
            cabinet=null; wavStatus=""; wavName="";
        }
        busy=true; writing=job!=null; failed=false; done=false; result=null;
        detail="Mantenha o app aberto e o USB conectado.";
        report="Neural Four 0.4.0 • Android "+Build.VERSION.RELEASE+" • "+Build.MODEL;
        if(writing) report+="\n"+job.info();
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
                    String status=job==null?"":job.slot>0?"NAM INSTALADO • "+job.title()+" • módulos anteriores conferidos\n":cabinet.lite()?"IR LITE INSTALADO • VXTB3 e IR CAB intactos\n":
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
        busy=false; writing=false; done=job!=null && r!=null; result=r; failed=r==null;
        if(done && job.slot>0) {
            namStatus=job.title()+" instalado. Use um NAM por patch.";
            capture=null;
        }
        report+="\n"+message;
        detail=failed?message:"Firmware 2.00  •  "+Math.round(r.free/1024f)+" KiB livres\nNAM "+(r.nam?"registrado":"ausente")+"  •  IR CAB "+(r.cab?"registrado":"ausente")+(r.lite?"  •  IR Lite registrado":"");
        layout();
    }
}
