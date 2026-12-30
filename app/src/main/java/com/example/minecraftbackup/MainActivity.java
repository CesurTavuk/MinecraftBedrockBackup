package com.example.minecraftbackup;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Build;
import android.os.Environment;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.database.Cursor;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.widget.*;
import android.graphics.Typeface;
import java.io.*;
import java.util.*;
import java.util.zip.*;

public class MainActivity extends Activity {
    private static final int PICK_TREE=10, CREATE_ZIP=11, PICK_ZIP=12, PICK_IMPORT_ZIP=13;
    private Uri rootUri;
    private final ArrayList<Entry> found = new ArrayList<>();
    private TextView status, scanSummary;
    private CheckBox worlds, resource, behavior, other;

    private static class WorldCandidate {
        String prefix,name;
        WorldCandidate(String p,String n){prefix=p;name=n;}
    }

    private static class Entry {
        Uri uri; String path, name, mime;
        Entry(Uri u,String p,String n,String m){uri=u;path=p;name=n;mime=m;}
        boolean dir(){return "vnd.android.document/directory".equals(mime);}
    }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xff101827);
        getWindow().setNavigationBarColor(0xff101827);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(1); page.setPadding(22,28,22,20);
        page.setBackgroundColor(0xff101827);
        TextView title=new TextView(this);
        title.setText("MINECRAFT BACKUP"); title.setTextSize(23);
        title.setTextColor(0xffffffff); title.setTypeface(null,Typeface.BOLD);
        page.addView(title);
        TextView sub=new TextView(this);
        sub.setText("Bedrock dünyalarını ve paketlerini yedekle");
        sub.setTextColor(0xffb8c4d8); sub.setPadding(0,8,0,18); page.addView(sub);
        ScrollView scroll=new ScrollView(this);
        LinearLayout body=new LinearLayout(this); body.setOrientation(1);
        scroll.addView(body); page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        status=label("Henüz Minecraft klasörü seçilmedi."); body.addView(status);
        addButton(body,"OTOMATİK TARAMA / KLASÖR SEÇ",()->pickTree());
        addButton(body,"SEÇİLİ KLASÖRÜ TARA",()->scan());
        scanSummary=label("Tarama sonuçları burada görünecek."); body.addView(scanSummary);
        TextView choose=label("Yedekleme içeriği"); choose.setTypeface(null,Typeface.BOLD); body.addView(choose);
        worlds=check("Dünyalar",true); resource=check("Kaynak paketleri",true);
        behavior=check("Davranış paketleri",true); other=check("Diğer dosyalar ve ayarlar",true);
        body.addView(worlds); body.addView(resource); body.addView(behavior); body.addView(other);
        addButton(body,"ZIP YEDEĞİ OLUŞTUR",()->createZip());
        addButton(body,"ZIP YEDEĞİNDEN GERİ YÜKLE",()->pickZip());
        addButton(body,"TEK TUŞLA MINECRAFTA AKTAR",()->pickImportZip());
        TextView importNote=label("Yedek ZIP içindeki dünyaları .mcworld olarak hazırlar ve Minecraft ile açar."); importNote.setTextSize(12); body.addView(importNote);
        TextView note=label("Not: Android, başka uygulamaların özel veri klasörlerini root olmadan açmaz. Tarama yalnızca senin izin verdiğin klasörün içinde çalışır. Gerekirse Minecraft'ın dışa aktarma özelliğini kullan."); 
        note.setTextSize(12); body.addView(note);
        setContentView(page);
    }

    private TextView label(String s){TextView t=new TextView(this);t.setText(s);t.setTextColor(0xffe6edf7);t.setTextSize(14);t.setPadding(0,10,0,12);return t;}
    private CheckBox check(String s,boolean c){CheckBox x=new CheckBox(this);x.setText(s);x.setTextColor(0xffe6edf7);x.setChecked(c);return x;}
    private void addButton(LinearLayout l,String s,Runnable r){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->r.run());l.addView(b);}

    private void pickTree(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i,PICK_TREE);
    }
    private void pickZip(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("application/zip");
        i.addCategory(Intent.CATEGORY_OPENABLE); startActivityForResult(i,PICK_ZIP);
    }
    private void pickImportZip(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/zip","application/octet-stream"});
        startActivityForResult(i,PICK_IMPORT_ZIP);
    }
    private void createZip(){
        if(rootUri==null){msg("Önce Minecraft klasörünü seç.");return;}
        if(found.isEmpty())scan();
        Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/zip"); i.putExtra(Intent.EXTRA_TITLE,"Minecraft_Backup_"+System.currentTimeMillis()+".zip");
        startActivityForResult(i,CREATE_ZIP);
    }

    @Override protected void onActivityResult(int req,int res,Intent data){
        super.onActivityResult(req,res,data);
        if(res!=RESULT_OK||data==null)return;
        if(req==PICK_TREE){
            rootUri=data.getData();
            getContentResolver().takePersistableUriPermission(rootUri,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            status.setText("Seçilen klasör: "+rootUri); scan();
        } else if(req==CREATE_ZIP){
            Uri out=data.getData(); new Thread(()->writeZip(out)).start();
        } else if(req==PICK_ZIP){
            if(rootUri==null){msg("Önce geri yükleme hedef klasörünü seç.");return;}
            Uri zip=data.getData(); new Thread(()->restoreZip(zip)).start();
        } else if(req==PICK_IMPORT_ZIP){
            Uri zip=data.getData(); new Thread(()->chooseWorldToImport(zip)).start();
        }
    }

    private void scan(){
        if(rootUri==null){msg("Önce klasör seç.");return;}
        found.clear();
        new Thread(()->{
            try{
                walk(rootUri,"",0);
                runOnUiThread(()->{
                    int w=0,r=0,b=0;
                    for(Entry e:found){
                        String p=e.path.toLowerCase(Locale.ROOT);
                        if(p.contains("minecraftworlds")||p.endsWith("level.dat"))w++;
                        if(p.contains("resource_packs"))r++;
                        if(p.contains("behavior_packs"))b++;
                    }
                    scanSummary.setText("Tarama tamamlandı\nBulunan öğe: "+found.size()+
                        "\nDünya izleri: "+w+" • Kaynak paketleri: "+r+" • Davranış paketleri: "+b);
                });
            } catch(Exception e){msg("Tarama hatası: "+e.getMessage());}
        }).start();
    }

    private void walk(Uri tree,String parent,int depth)throws Exception{
        if(depth>12||found.size()>20000)return;
        String id=DocumentsContract.getTreeDocumentId(tree);
        walkDocument(tree,id,parent,depth);
    }
    private void walkDocument(Uri tree,String did,String parent,int depth)throws Exception{
        if(depth>12||found.size()>20000)return;
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,did);
        try(Cursor c=getContentResolver().query(children,new String[]{
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE},null,null,null)){
            if(c==null)return;
            while(c.moveToNext()){
                String id=c.getString(0),n=c.getString(1),m=c.getString(2);
                Uri u=DocumentsContract.buildDocumentUriUsingTree(tree,id);
                String p=parent.isEmpty()?n:parent+"/"+n;
                found.add(new Entry(u,p,n,m));
                if("vnd.android.document/directory".equals(m))walkDocument(tree,id,p,depth+1);
            }
        }
    }

    private boolean include(Entry e){
        String p=e.path.toLowerCase(Locale.ROOT);
        if(worlds.isChecked()&&(p.contains("minecraftworlds")||p.contains("/worlds/")||p.endsWith("level.dat")||isSingleWorldFolder()))return true;
        if(resource.isChecked()&&p.contains("resource_packs"))return true;
        if(behavior.isChecked()&&p.contains("behavior_packs"))return true;
        if(other.isChecked()&&(p.contains("minecraftpe")||p.endsWith("options.txt")||p.endsWith("manifest.json")))return true;
        return false;
    }

    private boolean isSingleWorldFolder(){
        boolean hasLevel=false;
        for(Entry item:found){
            if(item.name.equalsIgnoreCase("level.dat")){hasLevel=true;break;}
        }
        if(!hasLevel)return false;
        for(Entry item:found){
            String p=item.path.toLowerCase(Locale.ROOT);
            if(p.contains("minecraftworlds")||p.contains("/worlds/"))return false;
        }
        return true;
    }

    private void writeZip(Uri out){
        try(OutputStream raw=getContentResolver().openOutputStream(out);
            ZipOutputStream z=new ZipOutputStream(new BufferedOutputStream(raw))){
            z.putNextEntry(new ZipEntry("Backup_Info.txt"));
            z.write(("Minecraft Bedrock Backup\nCreated: "+new Date()+"\n").getBytes("UTF-8"));
            z.closeEntry();
            byte[] buf=new byte[65536]; int count=0;
            for(Entry e:found){
                if(e.dir()||!include(e))continue;
                try(InputStream in=getContentResolver().openInputStream(e.uri)){
                    if(in==null)continue;
                    z.putNextEntry(new ZipEntry("Minecraft/"+e.path));
                    int n; while((n=in.read(buf))>0)z.write(buf,0,n);
                    z.closeEntry(); count++;
                }
            }
            int total=count; runOnUiThread(()->msg("ZIP yedeği oluşturuldu. Dosya sayısı: "+total));
        } catch(Exception e){msg("Yedekleme başarısız: "+e.getMessage());}
    }

    private void restoreZip(Uri zip){
        try(InputStream raw=getContentResolver().openInputStream(zip);
            ZipInputStream z=new ZipInputStream(new BufferedInputStream(raw))){
            byte[] buf=new byte[65536]; int count=0; ZipEntry en;
            while((en=z.getNextEntry())!=null){
                String name=en.getName();
                if(name.startsWith("/")||name.contains(".."))continue;
                if(en.isDirectory())continue;
                String rel=name.startsWith("Minecraft/")?name.substring(10):name;
                int slash=rel.lastIndexOf('/');
                String folder=slash<0?"":rel.substring(0,slash);
                Uri parent=findOrCreate(rootUri,folder);
                String file=slash<0?rel:rel.substring(slash+1);
                Uri dest=createFile(parent,file);
                try(OutputStream o=getContentResolver().openOutputStream(dest,"w")){
                    int n; while((n=z.read(buf))>0)o.write(buf,0,n);
                }
                count++; z.closeEntry();
            }
            int total=count; runOnUiThread(()->msg("Geri yükleme tamamlandı. Aktarılan dosya: "+total));
        } catch(Exception e){msg("Geri yükleme başarısız: "+e.getMessage());}
    }

    private void chooseWorldToImport(Uri backup){
        try{
            LinkedHashMap<String,WorldCandidate> worldsInZip=new LinkedHashMap<>();
            try(InputStream raw=getContentResolver().openInputStream(backup);
                ZipInputStream z=new ZipInputStream(new BufferedInputStream(raw))){
                ZipEntry e;
                while((e=z.getNextEntry())!=null){
                    if(e.isDirectory())continue;
                    String path=e.getName().replace('\\','/');
                    if(path.equals("level.dat")||path.endsWith("/level.dat")){
                        int cut=path.lastIndexOf('/');
                        String prefix=cut<0?"":path.substring(0,cut+1);
                        String folder=cut<0?"Dünya":path.substring(0,cut);
                        int last=folder.lastIndexOf('/');
                        if(last>=0)folder=folder.substring(last+1);
                        if(folder.isEmpty())folder="Minecraft Dünyası";
                        worldsInZip.put(prefix,new WorldCandidate(prefix,folder));
                    }
                    z.closeEntry();
                }
            }
            if(worldsInZip.isEmpty()){msg("Bu ZIP içinde level.dat bulunan bir Bedrock dünyası bulamadım.");return;}
            ArrayList<WorldCandidate> choices=new ArrayList<>(worldsInZip.values());
            runOnUiThread(()->{
                if(choices.size()==1){new Thread(()->writeMcworld(backup,choices.get(0))).start();return;}
                String[] names=new String[choices.size()];
                for(int i=0;i<choices.size();i++)names[i]=choices.get(i).name;
                new AlertDialog.Builder(this).setTitle("Minecraft'a aktarılacak dünyayı seç")
                    .setItems(names,(d,which)->new Thread(()->writeMcworld(backup,choices.get(which))).start())
                    .setNegativeButton("İptal",null).show();
            });
        }catch(Exception e){msg("Yedek okunamadı: "+e.getMessage());}
    }

    private void writeMcworld(Uri backup,WorldCandidate world){
        Uri output=null;
        try{
            if(Build.VERSION.SDK_INT<29){msg("Tek tuşla aktarım için Android 10 veya üzeri gerekiyor.");return;}
            String safe=world.name.replaceAll("[^a-zA-Z0-9 _-]","_").trim();
            if(safe.isEmpty())safe="Minecraft_Dunyasi";
            ContentValues values=new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME,safe+".mcworld");
            values.put(MediaStore.MediaColumns.MIME_TYPE,"application/x-mcworld");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/MinecraftBackups");
            values.put(MediaStore.MediaColumns.IS_PENDING,1);
            output=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
            if(output==null)throw new IOException("İndirme klasöründe dosya oluşturulamadı.");
            int copied=0;
            try(InputStream raw=getContentResolver().openInputStream(backup);
                ZipInputStream z=new ZipInputStream(new BufferedInputStream(raw));
                OutputStream rawOut=getContentResolver().openOutputStream(output,"w");
                ZipOutputStream outZip=new ZipOutputStream(new BufferedOutputStream(rawOut))){
                ZipEntry e; byte[] buf=new byte[65536];
                while((e=z.getNextEntry())!=null){
                    String path=e.getName().replace('\\','/');
                    if(!e.isDirectory()&&path.startsWith(world.prefix)){
                        String relative=path.substring(world.prefix.length());
                        if(!relative.isEmpty()&&!relative.startsWith("/")&&!relative.contains("../")&&!relative.equals("..")){
                            outZip.putNextEntry(new ZipEntry(relative));
                            int n;while((n=z.read(buf))>0)outZip.write(buf,0,n);
                            outZip.closeEntry();copied++;
                        }
                    }
                    z.closeEntry();
                }
                outZip.finish();
            }
            if(copied==0)throw new IOException("Dünyanın dosyaları yedekte bulunamadı.");
            ContentValues ready=new ContentValues();ready.put(MediaStore.MediaColumns.IS_PENDING,0);
            getContentResolver().update(output,ready,null,null);
            Uri finalUri=output;
            runOnUiThread(()->{
                try{
                    Intent open=new Intent(Intent.ACTION_VIEW);
                    open.setDataAndType(finalUri,"application/x-mcworld");
                    open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(open,"Minecraft ile aç"));
                }catch(Exception ex){
                    try{
                        Intent fallback=new Intent(Intent.ACTION_VIEW);
                        fallback.setDataAndType(finalUri,"application/octet-stream");
                        fallback.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(fallback,"Minecraft ile aç"));
                    }catch(Exception ignored){msg("Dünya hazırlandı ancak açacak uygulama bulunamadı. Downloads/MinecraftBackups klasörüne kaydedildi.");}
                }
            });
        }catch(Exception e){
            if(output!=null)try{getContentResolver().delete(output,null,null);}catch(Exception ignored){}
            msg("Minecraft'a aktarma başarısız: "+e.getMessage());
        }
    }

    private Uri findOrCreate(Uri parent,String path)throws Exception{
        if(path.isEmpty())return parent;
        Uri cur=parent;
        for(String part:path.split("/")){
            Uri next=findChild(cur,part);
            if(next==null)next=DocumentsContract.createDocument(getContentResolver(),cur,"vnd.android.document/directory",part);
            cur=next;
        }
        return cur;
    }
    private Uri findChild(Uri parent,String name)throws Exception{
        String id=DocumentsContract.getDocumentId(parent);
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(parent,id);
        try(Cursor c=getContentResolver().query(children,new String[]{
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME},null,null,null)){
            if(c!=null)while(c.moveToNext())if(name.equals(c.getString(1)))
                return DocumentsContract.buildDocumentUriUsingTree(parent,c.getString(0));
        }
        return null;
    }
    private Uri createFile(Uri parent,String name)throws Exception{
        Uri old=findChild(parent,name);
        if(old!=null)DocumentsContract.deleteDocument(getContentResolver(),old);
        return DocumentsContract.createDocument(getContentResolver(),parent,"application/octet-stream",name);
    }
    private void msg(String s){
        runOnUiThread(()->new AlertDialog.Builder(this).setMessage(s).setPositiveButton("Tamam",null).show());
    }
}