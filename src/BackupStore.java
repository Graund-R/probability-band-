package ru.graund.probabilityband;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Internal atomic checkpoint and separate user-owned documents. No storage permission or app-specific external path. */
public final class BackupStore {
    private static final int EXPORT=901, IMPORT=902, TREE=903;
    private static final int MAX_BYTES=8*1024*1024, KEEP_AUTO=10;
    private static final int FLAGS=Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private final GameActivity host;
    private final SharedPreferences data, config;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private boolean autoPending;
    private volatile boolean closed;
    private final Runnable autoTask=()->{autoPending=false; enqueueFolder(true);};

    BackupStore(GameActivity host) {
        this.host=host;
        data=host.getSharedPreferences("checkpoint_v1",Activity.MODE_PRIVATE);
        config=host.getSharedPreferences("external_backup",Activity.MODE_PRIVATE);
    }
    String readBundle(){return data.getString("bundle", "");}
    synchronized boolean writeBundle(String json){
        try {
            validateEnvelope(json);
            if(!data.edit().putString("bundle",json).commit()) return false;
            ui.post(()->{if(!closed&&config.getBoolean("auto",false)) scheduleAuto();});
            return true;
        }catch(Exception e){return false;}
    }
    private static void validateEnvelope(String json)throws Exception{
        if(json==null || json.getBytes(StandardCharsets.UTF_8).length>MAX_BYTES) throw new IOException("Файл слишком большой");
        JSONObject b=new JSONObject(json);
        if(!"polosa-backup".equals(b.optString("format"))||b.optInt("version")!=1)throw new IOException("Неверный формат");
        JSONObject states=b.getJSONObject("states");
        for(String key:new String[]{"classic","classicTest","green","greenTest"}) states.getJSONObject(key);
        b.getJSONObject("effects"); b.getString("savedAt");
    }
    private boolean access(Uri tree){
        if(tree==null)return false;
        for(UriPermission p:host.getContentResolver().getPersistedUriPermissions())
            if(tree.equals(p.getUri())&&p.isReadPermission()&&p.isWritePermission())return true;
        return false;
    }
    private Uri tree(){String t=config.getString("tree", ""); return t.isEmpty()?null:Uri.parse(t);}
    String status(){
        JSONObject b=new JSONObject();
        try{
            Uri t=tree(); b.put("folder",config.getString("folder", "")); b.put("access",access(t));
            b.put("auto",config.getBoolean("auto",false)); b.put("lastFile",config.getString("lastFile", ""));
            b.put("lastWhere",config.getString("lastWhere", "")); b.put("lastTime",config.getString("lastTime", ""));
            b.put("error",config.getString("error", ""));
        }catch(Exception e){try{b.put("error","Не удалось проверить доступ к внешней папке");}catch(Exception ignored){}}
        return b.toString();
    }
    private void emit(String event,String message,String contents){host.backupEvent(event,message,contents,status());}
    private void error(String msg){config.edit().putString("error",msg).apply();emit("status",msg,null);}
    private void scheduleAuto(){ui.removeCallbacks(autoTask);autoPending=true;ui.postDelayed(autoTask,1600);}
    void flushAuto(){if(autoPending){ui.removeCallbacks(autoTask);autoTask.run();}}
    void shutdown(){flushAuto();closed=true;ui.removeCallbacks(autoTask);worker.shutdown();}
    void setAuto(boolean enabled){ui.post(()->{
        if(enabled&&!access(tree())){error("Нет доступа к внешней папке. Выбери её заново.");return;}
        if(!config.edit().putBoolean("auto",enabled).commit()){error("Не удалось записать настройку автокопий");return;}
        if(enabled){scheduleAuto();}else{ui.removeCallbacks(autoTask);autoPending=false;}
        emit("status",enabled?"Автокопии включены. Запись после следующего сохранения.":"Автокопии выключены",null);
    });}
    void chooseFolder(){ui.post(()->{
        try{
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(FLAGS | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
            host.startActivityForResult(i,TREE);
        }catch(Exception e){error("Не удалось открыть выбор внешней папки");}
    });}
    void exportFile(){ui.post(()->{
        try{
            if(readBundle().isEmpty()){error("Сначала нужно прочитать внутренние сохранения");return;}
            Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/json");
            i.putExtra(Intent.EXTRA_TITLE,fileName(false));i.addFlags(FLAGS);host.startActivityForResult(i,EXPORT);
        }catch(Exception e){error("Не удалось открыть выбор файла");}
    });}
    void importFile(){ui.post(()->{
        try{
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);host.startActivityForResult(i,IMPORT);
        }catch(Exception e){error("Не удалось открыть выбор резервного файла");}
    });}
    boolean result(int request,int result,Intent intent){
        if(request!=EXPORT&&request!=IMPORT&&request!=TREE)return false;
        if(result!=Activity.RESULT_OK||intent==null||intent.getData()==null){emit("status","Операция отменена",null);return true;}
        final Uri uri=intent.getData();
        if(request==TREE){
            try{
                int grants=intent.getFlags()&FLAGS;
                if(grants!=FLAGS)throw new IOException("Нет разрешения на чтение и запись");
                host.getContentResolver().takePersistableUriPermission(uri,grants);
                if(!access(uri))throw new IOException("Постоянный доступ не получен");
                ui.removeCallbacks(autoTask);autoPending=false;
                boolean changed=!uri.equals(tree());
                SharedPreferences.Editor ed=config.edit().putString("tree",uri.toString()).putString("folder",where(uri,true)).putString("error","");
                if(changed)ed.putBoolean("auto",false).putString("ownAutos","[]").remove("lastAutoSnapshot").remove("lastFile").remove("lastWhere").remove("lastTime");
                if(!ed.commit())throw new IOException("Не удалось сохранить разрешение");
                emit("status","Папка выбрана. Запиши первую копию кнопкой «Записать копию сейчас».",null);
            }catch(Exception e){error("Не удалось сохранить доступ к папке: "+msg(e));}
            return true;
        }
        if(request==EXPORT){
            enqueue(()->{try{String snapshot=readBundle();validateEnvelope(snapshot);writeVerified(uri,snapshot);success(uri,where(uri,false),false);}
                catch(Exception e){error("Экспорт не подтверждён: "+msg(e));}});
        }else{
            enqueue(()->{try{byte[] bytes=readLimited(uri);emit("import","Файл прочитан: "+name(uri),StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString());}
                catch(Exception e){error("Не удалось прочитать файл: "+msg(e));}});
        }
        return true;
    }
    void copyNow(){ui.post(()->enqueueFolder(false));}
    private void enqueue(Runnable r){try{worker.execute(r);}catch(Exception e){error("Операция прервана; повтори после открытия приложения");}}
    private void enqueueFolder(boolean automatic){
        if(automatic&&!config.getBoolean("auto",false))return;
        final Uri folder=tree();final String snapshot=readBundle();
        enqueue(()->{
            try{
                if(folder==null||!access(folder))throw new IOException("Нет постоянного доступа; выбери папку заново");
                if(!folder.equals(tree()))return;
                if(automatic&&(!config.getBoolean("auto",false)||digest(snapshot).equals(config.getString("lastAutoSnapshot",""))))return;
                validateEnvelope(snapshot);
                Uri parent=DocumentsContract.buildDocumentUriUsingTree(folder,DocumentsContract.getTreeDocumentId(folder));
                Uri out=DocumentsContract.createDocument(host.getContentResolver(),parent,"application/json",fileName(automatic));
                if(out==null)throw new IOException("Провайдер не создал файл");
                writeVerified(out,snapshot);
                if(!folder.equals(tree())){emit("status","Копия проверена в ранее выбранной папке: "+name(out),null);return;}
                if(automatic){rememberAuto(folder,out,digest(snapshot));config.edit().putString("lastAutoSnapshot",digest(snapshot)).apply();}
                success(out,where(folder,true),automatic);
            }catch(Exception e){error((automatic?"Автокопия":"Внешняя копия")+" не подтверждена: "+msg(e));}
        });
    }
    private void rememberAuto(Uri folder,Uri out,String hash){
        // Delete only byte-identical dated automatic files created by this installation in this exact folder.
        try{
            JSONArray current=new JSONArray(config.getString("ownAutos","[]"));
            JSONObject owned=new JSONObject();owned.put("uri",out.toString());owned.put("hash",hash);current.put(owned);
            while(current.length()>KEEP_AUTO&&folder.equals(tree())){
                JSONObject record=current.optJSONObject(0);
                if(record==null){current.remove(0);continue;}
                Uri old=Uri.parse(record.getString("uri"));
                // A missing file, or one edited/replaced by the user, is no longer ours to delete.
                boolean unchanged;
                try{unchanged=name(old).startsWith("Polosa-auto-")&&digestBytes(readLimited(old)).equals(record.getString("hash"));}
                catch(Exception ignored){unchanged=false;}
                if(unchanged&&!DocumentsContract.deleteDocument(host.getContentResolver(),old))break;
                current.remove(0);
            }
            config.edit().putString("ownAutos",current.toString()).apply();
        }catch(Exception ignored){/* A retention failure never invalidates a verified new copy. */}
    }
    private void writeVerified(Uri uri,String contents)throws Exception{
        byte[] bytes=contents.getBytes(StandardCharsets.UTF_8);
        try(OutputStream out=host.getContentResolver().openOutputStream(uri,"wt")){
            if(out==null)throw new IOException("Провайдер не открыл файл для записи");out.write(bytes);out.flush();
        }
        if(!Arrays.equals(bytes,readLimited(uri)))throw new IOException("Содержимое после записи не совпало");
    }
    private byte[] readLimited(Uri uri)throws Exception{
        try(InputStream in=host.getContentResolver().openInputStream(uri);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            if(in==null)throw new IOException("Провайдер не открыл файл для чтения");byte[] buf=new byte[16384];int n;
            while((n=in.read(buf))!=-1){if(out.size()+n>MAX_BYTES)throw new IOException("Файл больше 8 МиБ");out.write(buf,0,n);}return out.toByteArray();
        }
    }
    private String name(Uri uri){
        try(Cursor c=host.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst()&&!c.isNull(0))return c.getString(0);
        }catch(Exception ignored){}
        String segment=uri.getLastPathSegment();return segment==null?"резервный файл":segment;
    }
    private String where(Uri uri,boolean folder){
        try{
            String document=folder?DocumentsContract.getTreeDocumentId(uri):DocumentsContract.getDocumentId(uri);
            return uri.getAuthority()+" · "+document;
        }catch(Exception e){return uri.getAuthority()+" · "+name(uri);}
    }
    private String digest(String value)throws Exception{return digestBytes(value.getBytes(StandardCharsets.UTF_8));}
    private String digestBytes(byte[] value)throws Exception{byte[] hash=MessageDigest.getInstance("SHA-256").digest(value);StringBuilder text=new StringBuilder();for(byte b:hash)text.append(String.format(Locale.US,"%02x",b&255));return text.toString();}
    private String fileName(boolean automatic){return "Polosa-"+(automatic?"auto-":"backup-")+new SimpleDateFormat("yyyyMMdd-HHmmss-SSS",Locale.US).format(new Date())+"-"+UUID.randomUUID().toString().substring(0,8)+".json";}
    private String msg(Exception e){String m=e.getMessage();return m==null?e.getClass().getSimpleName():m;}
    private void success(Uri uri,String location,boolean automatic){
        String when=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z",Locale.US).format(new Date());
        String n=name(uri);
        config.edit().putString("lastFile",n).putString("lastWhere",location).putString("lastTime",when).putString("error","").apply();
        emit("status",(automatic?"Автокопия":"Копия")+" записана и прочитана обратно: "+n,null);
    }
}
