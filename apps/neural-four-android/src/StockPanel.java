package io.github.fredericxs.neuralfour;

import android.app.AlertDialog;
import android.text.*;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.util.*;
import static android.view.ViewGroup.LayoutParams.*;
import static io.github.fredericxs.neuralfour.MainActivity.*;

/** Selection is local. Only the confirmation dialog can dispatch a write. */
final class StockPanel {
    private final MainActivity a;
    private final File root;
    Stock stock;
    String note="";
    private String search="";
    private int filter;
    private final String[] filters={"Todos","Instalados","Disponíveis","Seleção"};
    StockPanel(MainActivity a) { this.a=a; root=a.getNoBackupFilesDir(); }
    private void read() {
        try {
            Stock.Job job=new Stock.Job(Stock.catalog(a.getAssets().open("stock.tsv")));
            filter=0; search="";
            a.scan(new Install(job,root));
        } catch(IOException e) { note=e.getMessage(); a.layout(); }
    }
    void finish(Stock.Job job,boolean done) {
        stock=job.result;
        if(filter==4) filter=1;
        if(done) { filter=0; search=""; }
        if(job.map) {
            filter=1; search="";
            note="50 patches salvos conferidos. Os efeitos em uso ficam protegidos.";
            return;
        }
        note=done?"Alterações conferidas na Zoom.":job.preview?
            "Teste concluído • nenhuma gravação na pedaleira.":"";
    }
    void show(LinearLayout page,boolean wide) {
        LinearLayout body=a.add(page,a.box(wide?0:1),MATCH_PARENT,WRAP_CONTENT,18,0);
        LinearLayout side=a.add(body,a.box(1),wide?0:MATCH_PARENT,WRAP_CONTENT,0,wide?1:0);
        a.card(side);
        a.label(side,"G1X FOUR    /    2.00",12,MINT,true,0).setLetterSpacing(.10f);
        a.label(side,"Originais Zoom",25,FG,true,6);
        if(stock==null) {
            a.label(side,"Conecte a Zoom por OTG para consultar os efeitos instalados e os disponíveis. Esta etapa só lê a pedaleira.",16,DIM,false,12);
            a.label(side,"Os originais que faltarem no tablet podem ser baixados diretamente da Zoom. Seus NAM e IR ficam separados.",15,DIM,false,12);
            if(!note.isEmpty()) a.label(side,note,14,GOLD,true,10);
            a.button(side,"Ler originais da Zoom",true,v->read());
            return;
        }
        int n=0;
        for(Four.Effect e:stock.available.values()) if(e.installed) n++;
        a.label(side,n+" instalados   •   "+(stock.available.size()-n)+" disponíveis",15,DIM,false,8);
        if(stock.items.size()!=stock.available.size())
            a.label(side,(stock.items.size()-stock.available.size())+" fora da versão compatível • protegidos",14,GOLD,false,6);
        ProgressBar meter=a.add(side,new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal),MATCH_PARENT,a.dp(12),12,0);
        meter.setMax(3087950); meter.setProgress(3087950-stock.info.free);
        a.label(side,stock.info.free+" bytes livres",16,FG,true,6);
        LinearLayout actions=a.add(side,a.box(1),MATCH_PARENT,WRAP_CONTENT,8,0);
        a.button(side,"Atualizar e limpar seleção",false,v->read());
        a.add(body,new View(a),wide?a.dp(18):1,wide?1:a.dp(16),0,0);
        LinearLayout main=a.add(body,a.box(1),wide?0:MATCH_PARENT,WRAP_CONTENT,0,wide?1.45f:0);
        a.card(main);
        if(stock.references!=null) {
            a.button(main,filter==4?"Mostrar todos":"Mostrar instalados sem uso",false,v->{filter=filter==4?0:4; a.layout();});
        }
        EditText input=new EditText(a);
        input.setSingleLine(true); input.setHint("Buscar efeito ou categoria"); input.setText(search);
        input.setTextColor(FG); input.setHintTextColor(DIM); input.setTextSize(16);
        a.add(main,input,MATCH_PARENT,a.dp(52),0,0);
        LinearLayout tabs=a.add(main,a.box(0),MATCH_PARENT,WRAP_CONTENT,6,0);
        LinearLayout list=a.add(main,a.box(1),MATCH_PARENT,WRAP_CONTENT,8,0);
        for(int i=0;i<filters.length;i++) {
            final int f=i;
            if(i>0) a.add(tabs,new View(a),a.dp(4),1,0,0);
            Button b=a.tab(tabs,filters[i],f==filter,v->{filter=f; a.layout();});
            b.setTextSize(13);
        }
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {}
            public void afterTextChanged(Editable s) { search=s.toString(); rows(list,actions); }
        });
        actions(actions);
        rows(list,actions);
    }
    private void rows(LinearLayout list,LinearLayout actions) {
        list.removeAllViews();
        String last="";
        for(Stock.Item t:stock.items) {
            if(!stock.available.containsKey(t)) continue;
            boolean in=stock.installed(t), chosen=stock.selected.contains(t);
            if((filter==1 && !in) || (filter==2 && in) || (filter==3 && !chosen)) continue;
            Set<Integer> patches=stock.references==null?null:stock.references.get(t.id);
            if(filter==4 && (!in || patches!=null)) continue;
            String text=t.title+" "+t.file+" "+t.group();
            if(!text.toLowerCase(Locale.ROOT).contains(search.trim().toLowerCase(Locale.ROOT))) continue;
            if(!last.equals(t.group())) {
                last=t.group(); a.label(list,last.toUpperCase(Locale.ROOT),12,MINT,true,14);
            }
            if(in && patches!=null) {
                a.label(list,t.title+"    "+stock.version(t)+"  •  Em uso",15,DIM,true,14);
                a.label(list,"Patches "+patches,13,DIM,false,2);
                continue;
            }
            String tag=in?"Instalado • remover":stock.cached.contains(t)?"No tablet • instalar":"Baixar e instalar";
            a.option(list,t.title+"    "+stock.version(t)+"\n"+tag+"   ·   "+t.pages()+" B",chosen,v->{
                CheckBox b=(CheckBox)v;
                if(b.isChecked()) stock.selected.add(t); else stock.selected.remove(t);
                note=""; actions(actions);
                if(filter==3) rows(list,actions);
                else {
                    b.setTextColor(b.isChecked()?MINT:FG);
                    b.setBackground(a.shape(b.isChecked()?TINT:BG,12));
                }
            });
        }
        if(last.isEmpty()) a.label(list,"Nenhum efeito neste filtro.",15,DIM,false,14);
        a.button(list,"Voltar ao resumo",false,v->a.layout());
    }
    private void actions(LinearLayout side) {
        side.removeAllViews();
        if(!note.isEmpty()) a.label(side,note,15,GOLD,true,8);
        if(stock.selected.isEmpty()) {
            a.button(side,stock.references==null?"Mapear uso nos patches":"Atualizar uso nos patches",false,v->{
                try { a.scan(new Install(new Stock.Job(stock),root)); }
                catch(IOException e) { note=e.getMessage(); a.layout(); }
            });
            a.label(side,"Marque as alterações desejadas. O app verifica os patches salvos e copia cada efeito antes de remover.",15,DIM,false,10);
            return;
        }
        a.label(side,"Seleção  •  "+stock.selected.size(),18,FG,true,8);
        a.label(side,stock.summary(),14,MINT,false,6);
        int missing=stock.downloads().size();
        if(stock.minimum()>stock.info.free)
            a.label(side,"São necessários "+stock.minimum()+" bytes antes das remoções. Faça um lote menor.",14,GOLD,true,8);
        else if(missing!=0) {
            a.label(side,"O download usa a internet e salva os efeitos no tablet. Nenhuma gravação via USB.",14,DIM,false,8);
            a.button(side,"Baixar da Zoom ("+missing+")",true,v->download());
        } else {
            a.button(side,"Testar sem gravar",false,v->review(true));
            a.button(side,"Revisar alterações",true,v->review(false));
        }
        a.button(side,"Limpar seleção",false,v->{stock.selected.clear(); note=""; filter=0; a.layout();});
    }
    private void review(boolean preview) {
        try {
            Stock.Job plan=new Stock.Job(stock,preview);
            Install job=new Install(plan,root);
            if(preview) a.scan(job);
            else a.confirmChanges(job,plan.removing.isEmpty());
        } catch(IOException e) { note=e.getMessage(); a.layout(); }
    }
    private void download() {
        if(a.busy || a.blocked) return;
        List<Stock.Item> requests=stock.downloads();
        a.busy=true; a.preparing=true; a.report="Neural Four 0.8.0 • Download Zoom";
        a.detail="Baixando para o tablet…"; a.failed=false; a.done=false; a.layout();
        new Thread(()->{
            int n=0;
            String message;
            try {
                for(Stock.Item t:requests) {
                    a.update("Baixando "+t.title+" • "+(n+1)+"/"+requests.size());
                    t.download(root); n++;
                }
                message="Arquivos conferidos no tablet. Nada gravado na Zoom.";
            } catch(Exception e) {
                message="Falha no download de "+requests.get(n).title+" • "+e.getMessage()+". Nada gravado na Zoom.";
            }
            final String result=message;
            final int verified=n;
            a.runOnUiThread(()->{
                if(a.isDestroyed()) return;
                stock.cached.addAll(requests.subList(0,verified));
                note=result; a.report+="\n"+note;
                a.busy=false; a.preparing=false; a.layout();
            });
        },"Zoom-HTTPS").start();
    }
}
