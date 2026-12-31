package com.example.minecraftbackup;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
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
    private volatile boolean isScanning=false;
    private boolean permissionScreenOpened=false;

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
        getWindow().setStatusBarColor(0xff080f18);
        getWindow().setNavigationBarColor(0xff080f18);
        getWindow().getDecorView().setSystemUiVisibility(0);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(1);
        page.setPadding(dp(18),dp(16),dp(18),dp(14));
        page.setBackgroundColor(0xff080f18);

        LinearLayout top=new LinearLayout(this);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView brand=new TextView(this);
        brand.setText("◆  MINECRAFT BACKUP");
        brand.setTextColor(0xfff3f8f4); brand.setTextSize(20);
        brand.setTypeface(null,Typeface.BOLD);
        top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView version=new TextView(this);
        version.setText("BEDROCK  •  v1.0");
        version.setTextColor(0xff83e49a); version.setTextSize(10);
        version.setTypeface(null,Typeface.BOLD);
        top.addView(version); page.addView(top);

        TextView hero=new TextView(this);
        hero.setText("DÜNYALARIN GÜVENDE.");
        hero.setTextColor(0xff9fe9ad); hero.setTextSize(12);
        hero.setTypeface(null,Typeface.BOLD); hero.setPadding(0,dp(20),0,dp(4));
        page.addView(hero);
        TextView headline=new TextView(this);
        headline.setText("Yedekle. Koru.\nTek dokunuşla geri getir.");
        headline.setTextColor(0xfff5f8fa); headline.setTextSize(25);
        headline.setTypeface(null,Typeface.BOLD); page.addView(headline);
        TextView desc=new TextView(this);
        desc.setText("Minecraft Bedrock dünyalarını ve paketlerini yönet.");
        desc.setTextColor(0xff9aa9ba); desc.setTextSize(13);
        desc.setPadding(0,dp(7),0,dp(16)); page.addView(desc);

        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(false);
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(1); scroll.addView(body);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));

        LinearLayout stateCard=card(body);
        TextView stateTitle=sectionTitle("SİSTEM DURUMU"); stateCard.addView(stateTitle);
        status=label("●  Klasör izni bekleniyor");
        status.setTextColor(0xffa7efb3); status.setTextSize(14);
        stateCard.addView(status);
        scanSummary=label("Minecraft depolama alanı için izin bekleniyor.");
        scanSummary.setTextColor(0xffaab6c5); scanSummary.setTextSize(12);
        stateCard.addView(scanSummary);

        TextView actionsTitle=sectionTitle("KONTROL MERKEZİ");
        body.addView(actionsTitle);
        LinearLayout scanCard=card(body);
        TextView scanHead=cardHeading("⌕  OTOMATİK TARAMA");
        scanCard.addView(scanHead);
        TextView scanText=muted("Minecraft Bedrock otomatik algılanır ve erişilebilen kayıt alanları taranır. Android özel uygulama verilerini koruyabilir.");
        scanCard.addView(scanText);
        actionButton(scanCard,"MINECRAFT’I OTOMATİK TARA",true,()->requestScanPermission());
        actionButton(scanCard,"YENİDEN TARA",false,()->scan());
        actionButton(scanCard,"MINECRAFT’I AÇ / BAĞLAN",false,()->openMinecraft());

        LinearLayout backupCard=card(body);
        backupCard.addView(cardHeading("▣  YEDEKLEME AYARLARI"));
        TextView choose=muted("Yedeğe dahil edilecek içerikler");
        backupCard.addView(choose);
        worlds=check("Dünyalar",true); resource=check("Kaynak paketleri",true);
        behavior=check("Davranış paketleri",true); other=check("Diğer dosyalar ve ayarlar",true);
        backupCard.addView(worlds); backupCard.addView(resource);
        backupCard.addView(behavior); backupCard.addView(other);
        actionButton(backupCard,"ZIP YEDEĞİ OLUŞTUR",true,()->createZip());

        LinearLayout restoreCard=card(body);
        restoreCard.addView(cardHeading("↻  GERİ YÜKLEME"));
        restoreCard.addView(muted("Daha önce oluşturduğun ZIP yedeğini seç ve izin verilen klasöre geri yükle."));
        actionButton(restoreCard,"ZIP YEDEĞİNDEN GERİ YÜKLE",false,()->pickZip());

        LinearLayout importCard=card(body);
        importCard.addView(cardHeading("➜  MINECRAFT'A AKTAR"));
        importCard.addView(muted("Yedek ZIP içindeki dünyayı .mcworld dosyasına dönüştürür ve Minecraft ile açmayı dener."));
        actionButton(importCard,"TEK TUŞLA MINECRAFT'A AKTAR",true,()->pickImportZip());

        TextView note=muted("Android güvenliği nedeniyle Android/data gibi korumalı klasörler her cihazda açılamayabilir. Uygulama yalnızca Android'in verdiği klasör izinleri içinde çalışır.");
        note.setPadding(dp(4),dp(12),dp(4),dp(20)); body.addView(note);
        setContentView(page);
        detectMinecraft();
        requestScanPermission();
    }

    private int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
    private LinearLayout card(LinearLayout parent){
        LinearLayout box=new LinearLayout(this); box.setOrientation(1);
        box.setPadding(dp(15),dp(13),dp(15),dp(14));
        box.setBackgroundColor(0xff111e2b);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.bottomMargin=dp(12); parent.addView(box,lp); return box;
    }
    private TextView sectionTitle(String s){
        TextView t=new TextView(this); t.setText(s); t.setTextColor(0xff7e91a5);
        t.setTextSize(11); t.setTypeface(null,Typeface.BOLD);
        t.setPadding(dp(2),dp(12),0,dp(8)); return t;
    }
    private TextView cardHeading(String s){
        TextView t=new TextView(this); t.setText(s); t.setTextColor(0xfff0f6f2);
        t.setTextSize(16); t.setTypeface(null,Typeface.BOLD);
        t.setPadding(0,0,0,dp(7)); return t;
    }
    private TextView muted(String s){
        TextView t=label(s); t.setTextColor(0xffaab8c7); t.setTextSize(12);
        t.setPadding(0,dp(2),0,dp(8)); return t;
    }
    private void actionButton(LinearLayout l,String s,boolean primary,Runnable r){
        Button b=new Button(this); b.setText(s); b.setAllCaps(false);
        b.setTextSize(12); b.setTypeface(null,Typeface.BOLD);
        b.setTextColor(primary?0xff07130b:0xffa5edb4);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(primary?0xff75dc8c:0xff203a2b));
        b.setMinHeight(dp(48)); b.setOnClickListener(v->r.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(5); l.addView(b,lp);
    }

    private TextView label(String s){TextView t=new TextView(this);t.setText(s);t.setTextColor(0xffe6edf7);t.setTextSize(14);t.setPadding(0,10,0,12);return t;}
    private CheckBox check(String s,boolean c){CheckBox x=new CheckBox(this);x.setText(s);x.setTextColor(0xffe6edf7);x.setChecked(c);return x;}
    private void addButton(LinearLayout l,String s,Runnable r){actionButton(l,s,false,r);}

    private void pickTree(){
        new AlertDialog.Builder(this)
            .setTitle("Minecraft klasörünü seç")
            .setMessage("Android ana klasörünü seçme; Android bunu engeller. Ekranda Android > media klasörünü aç. İçinde com.mojang.minecraftpe varsa onu, yoksa media klasörünü seç. Uygulama izin verilen klasörün altını tarayacak. Android/data klasörü Android tarafından korunduğu için seçilemez.")
            .setPositiveButton("KLASÖR SEÇ",(d,w)->{
                Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                startActivityForResult(i,PICK_TREE);
            }).setNegativeButton("İptal",null).show();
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
        if(found.isEmpty()){msg("Önce Minecraft’ı tara ve bulunan dosyaları kontrol et.");return;}
        Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/zip"); i.putExtra(Intent.EXTRA_TITLE,"Minecraft_Backup_"+System.currentTimeMillis()+".zip");
        startActivityForResult(i,CREATE_ZIP);
    }

    @Override protected void onActivityResult(int req,int res,Intent data){
        super.onActivityResult(req,res,data);
        if(req==20){ permissionScreenOpened=false; if(hasScanPermission()) scan(); else { status.setText("● Tarama izni verilmedi"); scanSummary.setText("İzin verilmedi; tarama yapılmadı."); } return; }
        if(res!=RESULT_OK||data==null)return;
        if(req==PICK_TREE){
            rootUri=data.getData();
            getContentResolver().takePersistableUriPermission(rootUri,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            getPreferences(MODE_PRIVATE).edit().putString("minecraft_tree",rootUri.toString()).apply();
            String selected=DocumentsContract.getTreeDocumentId(rootUri);
            if(selected.contains(":"))selected=selected.substring(selected.indexOf(':')+1);
            if(selected.contains("/"))selected=selected.substring(selected.lastIndexOf('/')+1);
            if(selected.isEmpty())selected="Seçilen klasör";
            status.setText("●  Klasör izni verildi: "+selected); scan();
        } else if(req==CREATE_ZIP){
            Uri out=data.getData(); new Thread(()->writeZip(out)).start();
        } else if(req==PICK_ZIP){
            if(rootUri==null){msg("Geri yükleme hedefi için bir klasör seçmen gerekiyor.");return;}
            Uri zip=data.getData(); new Thread(()->restoreZip(zip)).start();
        } else if(req==PICK_IMPORT_ZIP){
            Uri zip=data.getData(); new Thread(()->chooseWorldToImport(zip)).start();
        }
    }

    private boolean hasScanPermission(){
        return Build.VERSION.SDK_INT<30 || Environment.isExternalStorageManager();
    }

    private void requestScanPermission(){
        if(hasScanPermission()){scan();return;}
        new AlertDialog.Builder(this)
            .setTitle("Minecraft dosyalarını tarama izni")
            .setMessage("Minecraft dünyalarını ve paketlerini otomatik bulabilmek için dosya erişim izni gerekiyor. İzin ver seçeneği Android'in izin ekranını açar. Reddet dersen tarama yapılmaz.")
            .setPositiveButton("İZİN VER",(d,w)->{
                try{
                    Intent i=new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:"+getPackageName()));
                    permissionScreenOpened=true; startActivityForResult(i,20);
                }catch(Exception e){msg("Android izin ekranı açılamadı: "+e.getMessage());}
            })
            .setNegativeButton("REDDET",(d,w)->{
                scanSummary.setText("Tarama izni reddedildi. İzin vermeden otomatik tarama yapılamaz.");
                status.setText("●  Tarama izni verilmedi");
            }).setCancelable(false).show();
    }

    @Override protected void onResume(){
        super.onResume();
        if(status!=null && permissionScreenOpened){
            permissionScreenOpened=false;
            if(hasScanPermission()) scan();
        }
    }
    private void detectMinecraft(){
        if(getPackageManager().getLaunchIntentForPackage("com.mojang.minecraftpe")!=null){
            status.setText("● Minecraft Bedrock bulundu");
            scanSummary.setText("Minecraft kurulu. Erişilebilir kayıt klasörleri taranabilir; özel uygulama verileri Android tarafından korunur.");
        } else {
            status.setText("● Minecraft bulunamadı");
            scanSummary.setText("Minecraft Bedrock bu cihazda kurulu görünmüyor.");
        }
    }
    private void openMinecraft(){
        Intent i=getPackageManager().getLaunchIntentForPackage("com.mojang.minecraftpe");
        if(i==null){msg("Minecraft Bedrock bulunamadı.");return;}
        try{startActivity(i);}catch(Exception e){msg("Minecraft açılamadı: "+e.getMessage());}
    }
    private void scan(){
        if(!hasScanPermission()){requestScanPermission();return;}
        if(isScanning)return;
        isScanning=true; found.clear();
        status.setText("● Tarama sürüyor...");
        scanSummary.setText("Minecraft klasörleri kontrol ediliyor. Lütfen bekle.");
        new Thread(()->{
            try{
                File storage=Environment.getExternalStorageDirectory();
                ArrayList<File> bases=new ArrayList<>();
                bases.add(new File(storage,"Android/media/com.mojang.minecraftpe"));
                bases.add(new File(storage,"games/com.mojang"));
                bases.add(new File(storage,"Minecraft"));
                bases.add(new File(storage,"Android/data/com.mojang.minecraftpe/files/games/com.mojang"));
                HashSet<String> seen=new HashSet<>(); int accessible=0;
                for(File base:bases) if(base.exists()&&base.canRead()){accessible++;walkFiles(base,"",0,seen);}
                final int roots=accessible, total=found.size();
                HashSet<String> ws=new HashSet<>(),rs=new HashSet<>(),bs=new HashSet<>();
                for(Entry e:found){
                    String p=e.path.replace('\\\\','/').toLowerCase(Locale.ROOT);
                    if(p.endsWith("/level.dat"))ws.add(p.substring(0,p.length()-10));
                    collectPack(p,"resource_packs",rs); collectPack(p,"behavior_packs",bs);
                }
                final int wc=ws.size(),rc=rs.size(),bc=bs.size();
                runOnUiThread(()->{
                    isScanning=false;
                    if(roots==0){
                        status.setText("● Minecraft depolamasına erişilemedi");
                        scanSummary.setText("Minecraft kurulu olabilir ancak Android kayıt klasörlerine erişim vermedi. Tarama başarılı sayılmadı. Erişilebilir kök: 0.");
                    }else{
                        status.setText("● Tarama tamamlandı");
                        scanSummary.setText("Bulunan öğe: "+total+"\\nDünyalar: "+wc+" • Kaynak paketleri: "+rc+" • Davranış paketleri: "+bc+"\\nErişilebilen klasör: "+roots);
                    }
                });
            }catch(Exception e){isScanning=false;runOnUiThread(()->{status.setText("● Tarama başarısız");scanSummary.setText(e.getMessage());});}
        }).start();
    }
    private void collectPack(String p,String folder,HashSet<String> out){
        int i=p.indexOf(folder+"/");
        if(i>=0){String rest=p.substring(i+folder.length()+1);int slash=rest.indexOf('/');if(slash>0)out.add(rest.substring(0,slash));}
    }

    private void walkFiles(File dir,String parent,int depth,HashSet<String> seen){
        if(depth>12||found.size()>20000||!dir.canRead())return;
        File[] children=dir.listFiles(); if(children==null)return;
        for(File f:children){
            if(found.size()>20000)return;
            String path=parent.isEmpty()?f.getName():parent+"/"+f.getName();
            if(!seen.add(f.getAbsolutePath()))continue;
            String mime=f.isDirectory()?"vnd.android.document/directory":"application/octet-stream";
            found.add(new Entry(Uri.fromFile(f),path,f.getName(),mime));
            if(f.isDirectory())walkFiles(f,path,depth+1,seen);
        }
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