package io.github.fredericxs.neuralfour;

import android.app.Activity;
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
    @Override public void onCreate(Bundle b) {super.onCreate(b); layout();}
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
        TextView badge=label(top,"SÓ LEITURA",11,MINT,true,0);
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
        run=button(left,"Consultar pedaleira",true,v->scan());
        copy=button(left,"Copiar relatório",false,v->{
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Neural Four",report));
            Toast.makeText(this,"Relatório copiado",Toast.LENGTH_SHORT).show();
        });
        session=label(left,"",13,DIM,false,16);
        add(body,new View(this),wide?dp(20):1,wide?1:dp(18),0,0);
        LinearLayout right=add(body,box(1),wide?0:MATCH_PARENT,WRAP_CONTENT,0,wide?1.2f:0);
        card(right);
        label(right,"Catálogo de efeitos",23,FG,true,0);
        stats=label(right,"",16,DIM,false,8);
        catalogue=add(right,box(1),MATCH_PARENT,WRAP_CONTENT,12,0);
        label(page,"Neural Four  0.1.0     /     Teste local para firmware 2.00",12,DIM,false,18);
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
        state.setText(busy?"Consultando…":failed?"Consulta interrompida":ok?"Leitura concluída":"Pronto para conectar");
        state.setTextColor(failed?GOLD:ok?MINT:FG);
        hint.setText(detail);
        run.setText(busy?"Aguarde…":ok?"Atualizar leitura":"Consultar pedaleira");
        run.setEnabled(!busy); run.setAlpha(busy?.5f:1);
        copy.setVisibility(!busy && !report.isEmpty()?View.VISIBLE:View.GONE);
        session.setText(report); session.setVisibility(report.isEmpty()?View.GONE:View.VISIBLE);
        session.setTextIsSelectable(true);
        catalogue.removeAllViews();
        if(!ok) {
            stats.setText("A consulta mostra o firmware, o espaço livre e os arquivos de efeito registrados.");
            label(catalogue,"01     Identificar a Zoom",16,FG,true,10);
            label(catalogue,"02     Consultar a memória",16,FG,true,20);
            label(catalogue,"03     Verificar o catálogo",16,FG,true,20);
            label(catalogue,"A sessão não altera patches, efeitos ou firmware. Nenhum dado é enviado pela internet.",14,DIM,false,28);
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
    void scan() {
        if(busy) return;
        busy=true; failed=false; result=null;
        detail="Mantenha o USB conectado até o fim da leitura.";
        report="Neural Four 0.1.0 • Android "+Build.VERSION.RELEASE+" • "+Build.MODEL;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        layout();
        new Thread(()->{
            try {
                Four.Result r=new UsbMidi(getApplicationContext(),this::update).scan();
                runOnUiThread(()->finishRead(r,r.report()));
            } catch(Exception e) {
                String what=e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();
                runOnUiThread(()->finishRead(null,what));
            }
        },"Four-USB").start();
    }
    void finishRead(Four.Result r,String message) {
        if(isDestroyed()) return;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        busy=false; result=r; failed=r==null;
        report+="\n"+message;
        detail=failed?message:"Firmware 2.00  •  "+Math.round(r.free/1024f)+" KiB livres\nNAM "+(r.nam?"registrado":"ausente")+"  •  IR CAB "+(r.cab?"registrado":"ausente");
        layout();
    }
}
