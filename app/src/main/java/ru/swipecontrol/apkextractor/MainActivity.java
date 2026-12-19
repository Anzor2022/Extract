package ru.swipecontrol.apkextractor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.io.File;
import java.io.OutputStream;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int EXPORT=501, BG=0xff10151d, ORANGE=0xffff922b, MUTED=0xffa9b5c5;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final List<App> all=new ArrayList<>(), shown=new ArrayList<>();
    private TextView status;
    private EditText search;
    private Switch systemOnly;
    private Button reload,save;
    private ListView list;
    private BaseAdapter adapter;
    private String selectedPackage="";
    private boolean busy=false;
    static final class App {
        final String pkg,label;final boolean system;
        App(String p,String l,boolean s){pkg=p;label=l;system=s;}
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if(state!=null)selectedPackage=state.getString("selected","");
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18),dp(10),dp(18),dp(10));root.setBackgroundColor(BG);
        TextView header=text("APK Extractor",28,Color.WHITE);header.setTypeface(null,Typeface.BOLD);root.addView(header);
        root.addView(text("Выбери программу, которая уже переносит окна свайпом.",16,MUTED));
        search=new EditText(this);search.setSingleLine(true);search.setHint("Название или пакет: swipe, gesture, car…");
        search.setTextSize(17);root.addView(search);
        systemOnly=new Switch(this);systemOnly.setText("Только системные приложения");systemOnly.setTextSize(16);root.addView(systemOnly);
        status=text("Чтение списка приложений…",15,ORANGE);root.addView(status);
        list=new ListView(this);list.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        adapter=new BaseAdapter(){
            public int getCount(){return shown.size();}
            public Object getItem(int i){return shown.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View unused,ViewGroup parent){
                App a=shown.get(i);
                LinearLayout item=new LinearLayout(MainActivity.this);item.setOrientation(LinearLayout.VERTICAL);
                item.setPadding(dp(12),dp(9),dp(12),dp(9));
                item.setBackgroundColor(a.pkg.equals(selectedPackage)?0xff443020:0xff15202d);
                TextView name=text(a.label,18,Color.WHITE);name.setTypeface(null,Typeface.BOLD);item.addView(name);
                item.addView(text(a.pkg+(a.system?"  ·  системное":""),13,MUTED));
                return item;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent,view,position,id)->{
            if(busy)return;
            App app=shown.get(position);selectedPackage=app.pkg;adapter.notifyDataSetChanged();
            updateStatus();
            new AlertDialog.Builder(this).setTitle(app.label)
                .setMessage(app.pkg+"\n\nСохранить APK и отчёт о системных разрешениях? Личные данные приложения не копируются.")
                .setNegativeButton("Отмена",null)
                .setNeutralButton("Разрешения",(d,w)->showReport(app.pkg))
                .setPositiveButton("Экспорт ZIP",(d,w)->chooseDestination()).show();
        });
        root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout buttons=new LinearLayout(this);
        reload=button("Обновить",this::load);save=button("Экспорт ZIP",this::chooseDestination);
        buttons.addView(reload,new LinearLayout.LayoutParams(0,dp(56),1));
        buttons.addView(save,new LinearLayout.LayoutParams(0,dp(56),1));root.addView(buttons);
        root.addView(text("Без root, специальных возможностей и перехвата касаний. Сохранение — только выбранного APK.",13,MUTED));
        setContentView(root);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){filter();}
            public void afterTextChanged(Editable e){}
        });
        systemOnly.setOnCheckedChangeListener((v,checked)->filter());
        load();
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String t,int size,int color){
        TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(color);return v;
    }
    private Button button(String text,Runnable action){
        Button b=new Button(this);b.setText(text);b.setTextSize(16);b.setAllCaps(false);b.setOnClickListener(v->action.run());return b;
    }
    private void setBusy(boolean b){
        busy=b;reload.setEnabled(!b);save.setEnabled(!b&&!selectedPackage.isEmpty());list.setEnabled(!b);
    }
    private void updateStatus(){
        if(busy)return;
        status.setText("Найдено: "+shown.size()+" / "+all.size()+(selectedPackage.isEmpty()?"":" · "+selectedPackage));
        save.setEnabled(!selectedPackage.isEmpty());
    }
    private void filter(){
        String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for(App a:all)if((!systemOnly.isChecked()||a.system)&&(a.label.toLowerCase(Locale.ROOT).contains(q)||a.pkg.toLowerCase(Locale.ROOT).contains(q)))shown.add(a);
        adapter.notifyDataSetChanged();updateStatus();
    }
    private void load(){
        if(busy)return;
        setBusy(true);status.setText("Чтение списка приложений…");
        worker.execute(()->{
            ArrayList<App> found=new ArrayList<>();
            String error=null;
            try{
                PackageManager pm=getPackageManager();
                for(ApplicationInfo ai:pm.getInstalledApplications(0)){
                    if(ai.packageName.equals(getPackageName()))continue;
                    String label;
                    try{label=String.valueOf(ai.loadLabel(pm));}catch(Exception e){label=ai.packageName;}
                    boolean system=(ai.flags&(ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0;
                    found.add(new App(ai.packageName,label,system));
                }
                Collections.sort(found,(a,b)->{int c=a.label.compareToIgnoreCase(b.label);return c==0?a.pkg.compareTo(b.pkg):c;});
            }catch(Exception e){error=e.getClass().getSimpleName();}
            final String failure=error;
            runOnUiThread(()->{
                if(isDestroyed())return;
                all.clear();all.addAll(found);setBusy(false);filter();
                if(failure!=null)status.setText("Ошибка списка: "+failure);
            });
        });
    }
    private void showReport(String pkg){
        if(busy)return;setBusy(true);status.setText("Чтение разрешений…");
        worker.execute(()->{
            String result;
            try{result=readReport(pkg);}catch(Exception e){result="Ошибка: "+e.getClass().getSimpleName();}
            final String report=result;
            runOnUiThread(()->{
                if(isDestroyed())return;
                setBusy(false);updateStatus();
                ScrollView scroll=new ScrollView(this);
                TextView t=text(report,14,Color.WHITE);t.setTextIsSelectable(true);t.setPadding(dp(15),dp(12),dp(15),dp(12));scroll.addView(t);
                new AlertDialog.Builder(this).setTitle("Сведения о приложении").setView(scroll).setPositiveButton("Закрыть",null).show();
            });
        });
    }
    private String readReport(String pkg)throws PackageManager.NameNotFoundException{
        PackageManager pm=getPackageManager();
        PackageInfo info=pm.getPackageInfo(pkg,PackageManager.GET_PERMISSIONS|PackageManager.GET_ACTIVITIES|
                PackageManager.GET_SERVICES|PackageManager.GET_RECEIVERS|PackageManager.GET_PROVIDERS);
        ApplicationInfo ai=info.applicationInfo;
        StringBuilder b=new StringBuilder("APK Extractor — локальный отчёт\n");
        line(b,"Android",Build.VERSION.RELEASE+" / API "+Build.VERSION.SDK_INT);
        line(b,"Модель ГУ",Build.MANUFACTURER+" "+Build.MODEL);
        line(b,"Сборка ГУ",Build.DISPLAY);
        line(b,"Package",pkg);
        line(b,"Label",ai.loadLabel(pm));
        line(b,"Version",info.versionName);
        line(b,"Version code",Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode);
        line(b,"Target SDK",ai.targetSdkVersion);
        if(Build.VERSION.SDK_INT>=24)line(b,"Min SDK",ai.minSdkVersion);
        line(b,"System app",(ai.flags&ApplicationInfo.FLAG_SYSTEM)!=0);
        line(b,"Updated system app",(ai.flags&ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)!=0);
        line(b,"Flags",String.format(Locale.ROOT,"0x%08X",ai.flags));
        line(b,"Platform signature match",pm.checkSignatures("android",pkg)==PackageManager.SIGNATURE_MATCH);
        line(b,"Base file",ai.sourceDir==null?"not exposed":new File(ai.sourceDir).getName());
        line(b,"Split APK count",ai.splitSourceDirs==null?0:ai.splitSourceDirs.length);
        b.append("\n=== REQUESTED PERMISSIONS ===\n");
        if(info.requestedPermissions!=null)for(int i=0;i<info.requestedPermissions.length;i++){
            boolean granted=info.requestedPermissionsFlags!=null && i<info.requestedPermissionsFlags.length &&
                    (info.requestedPermissionsFlags[i]&PackageInfo.REQUESTED_PERMISSION_GRANTED)!=0;
            b.append(granted?"granted  ":"declared ").append(info.requestedPermissions[i]).append('\n');
        }
        components(b,"ACTIVITIES",info.activities);
        components(b,"SERVICES",info.services);
        components(b,"RECEIVERS",info.receivers);
        components(b,"PROVIDERS",info.providers);
        b.append("\nОтчёт содержит только метаданные пакета. Не содержит личных файлов, аккаунтов или данных приложения.\n");
        return b.toString();
    }
    private static void line(StringBuilder b,String title,Object value){b.append(title).append(": ").append(value==null?"—":value).append('\n');}
    private static void components(StringBuilder b,String title,ComponentInfo[] list){
        b.append("\n=== ").append(title).append(" ===\n");
        if(list==null || list.length==0){b.append("—\n");return;}
        for(ComponentInfo c:list){
            b.append(c.name).append(" [exported=").append(c.exported).append(", enabled=").append(c.enabled).append("]");
            String permission=null;
            if(c instanceof ActivityInfo)permission=((ActivityInfo)c).permission;
            if(c instanceof ServiceInfo)permission=((ServiceInfo)c).permission;
            if(c instanceof ProviderInfo){
                ProviderInfo p=(ProviderInfo)c;
                b.append(" authority=").append(p.authority).append(" readPermission=").append(p.readPermission).append(" writePermission=").append(p.writePermission);
            }
            if(permission!=null)b.append(" permission=").append(permission);
            b.append('\n');
        }
    }
    private void chooseDestination(){
        if(busy || selectedPackage.isEmpty())return;
        if(Build.VERSION.SDK_INT>=29){
            new AlertDialog.Builder(this).setTitle("Куда сохранить ZIP?")
                .setItems(new String[]{"Выбрать место / USB","В папку Download"},(d,i)->{
                    if(i==0)openPicker();else exportZip(null,selectedPackage,true);
                }).setNegativeButton("Отмена",null).show();
        }else openPicker();
    }
    private void openPicker(){
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");intent.putExtra(Intent.EXTRA_TITLE,fileName(selectedPackage));
        try{startActivityForResult(intent,EXPORT);}
        catch(ActivityNotFoundException e){
            if(Build.VERSION.SDK_INT>=29){
                new AlertDialog.Builder(this).setTitle("Файловый менеджер недоступен")
                    .setMessage("Сохранить ZIP в папку Download?")
                    .setNegativeButton("Отмена",null)
                    .setPositiveButton("Сохранить",(d,w)->exportZip(null,selectedPackage,true)).show();
            }else Toast.makeText(this,"На ГУ нет системного выбора файла. Экспорт недоступен.",Toast.LENGTH_LONG).show();
        }
    }
    private static String fileName(String pkg){
        return pkg.replaceAll("[^a-zA-Z0-9._-]","_")+"-apk.zip";
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode!=EXPORT||resultCode!=RESULT_OK||data==null||data.getData()==null||selectedPackage.isEmpty())return;
        exportZip(data.getData(),selectedPackage,false);
    }
    private void exportZip(Uri destination,String pkg,boolean downloads){
        if(busy)return;
        setBusy(true);status.setText("Сохраняю выбранный APK…");
        worker.execute(()->{
            String message;
            Uri target=destination;
            boolean pending=false;
            try{
                ApplicationInfo ai=getPackageManager().getApplicationInfo(pkg,0);
                if(ai.sourceDir==null)throw new java.io.IOException("No base APK");
                List<File> files=new ArrayList<>();files.add(new File(ai.sourceDir));
                if(ai.splitSourceDirs!=null)for(String path:ai.splitSourceDirs)if(path!=null)files.add(new File(path));
                String metadata;
                try{metadata=readReport(pkg);}catch(Exception e){metadata="Package: "+pkg+"\nMetadata error: "+e.getClass().getSimpleName();}
                if(downloads && Build.VERSION.SDK_INT>=29){
                    ContentValues values=new ContentValues();
                    values.put(MediaStore.MediaColumns.DISPLAY_NAME,fileName(pkg));
                    values.put(MediaStore.MediaColumns.MIME_TYPE,"application/zip");
                    values.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS);
                    values.put(MediaStore.MediaColumns.IS_PENDING,1);
                    target=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
                    pending=true;
                }
                if(target==null)throw new java.io.IOException("No destination");
                try(OutputStream out=getContentResolver().openOutputStream(target,"wt")){
                    if(out==null)throw new java.io.IOException("No output");
                    ZipExport.Result result=ZipExport.write(out,files,metadata);
                    message=result.complete()?"Готово: "+result.copied+" APK в ZIP":"Неполный экспорт: "+result.copied+" из "+result.total+". См. report.txt";
                }
                if(pending && Build.VERSION.SDK_INT>=29){
                    ContentValues values=new ContentValues();values.put(MediaStore.MediaColumns.IS_PENDING,0);
                    getContentResolver().update(target,values,null,null);pending=false;
                    message+="\nПапка Download.";
                }
            }catch(Exception e){
                message="Экспорт не завершён: "+e.getClass().getSimpleName()+". Файл может быть неполным.";
            }finally{
                if(pending && target!=null && Build.VERSION.SDK_INT>=29){
                    // Publish the incomplete file with a visible error; do not silently claim success.
                    try{ContentValues values=new ContentValues();values.put(MediaStore.MediaColumns.IS_PENDING,0);getContentResolver().update(target,values,null,null);}catch(Exception ignored){}
                }
            }
            final String resultText=message;
            runOnUiThread(()->{
                if(isDestroyed())return;
                setBusy(false);status.setText(resultText);
                new AlertDialog.Builder(this).setTitle("Результат экспорта").setMessage(resultText).setPositiveButton("OK",null).show();
            });
        });
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("selected",selectedPackage);}
    @Override protected void onDestroy(){worker.shutdown();super.onDestroy();}
}
