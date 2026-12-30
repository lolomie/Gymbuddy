package de.gymos.compactpilot;

import android.app.Activity;
import android.content.*;
import android.os.*;
import android.widget.*;
import android.view.View;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Separate debug lab. Only fixed synthetic cases and typed outputs; no training app access. */
public final class PilotActivity extends Activity {
    private static final int PICK=20;
    private static final Set<String> OUTCOMES=new HashSet<>(Arrays.asList("literal_pass","review","rejected","runtime","timeout","busy","interrupted","resource_unknown","low_ram_device","low_memory","available_ram","total_ram","thermal_severe","unsupported_arch","synthetic_only","cache_unavailable","bind_failed","worker_died","cancelled","protocol"));
    private static final Set<String> PHASES=new HashSet<>(Arrays.asList("START","VERIFY","INITIALIZE","CONVERSATION","GENERATE","OUTPUT"));
    private static final Set<String> TIMES=new HashSet<>(Arrays.asList("UNKNOWN","LT1S","LT5S","LT15S","LT30S","GE30S"));
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Set<Button> actions=new HashSet<>();
    private final Set<Button> safeActions=new HashSet<>();
    private volatile AtomicBoolean importCancel;
    private volatile CancellationSignal importSignal;
    private volatile InputStream importStream;
    private static final AtomicReference<PilotActivity> OWNER=new AtomicReference<>();
    private static final AtomicBoolean PROCESS_FATAL=new AtomicBoolean();
    private boolean importing,bound,pending,destroyed,picking,fatal;
    private long cooldownUntil;
    private String requestId;
    private PilotSpec.Case selected;
    private Messenger remote;
    private TextView status;
    private CheckBox consent;
    private Button cancel;
    private SharedPreferences prefs;
    private final Runnable expire=()->finishRequest("timeout",null,true);
    private final Messenger inbound=new Messenger(new Handler(Looper.getMainLooper(),this::receive));
    private ServiceConnection connection;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("pilot_state",MODE_PRIVATE);
        boolean interrupted=prefs.getBoolean("pending",false)||prefs.getBoolean("importPending",false);
        if(interrupted&&OWNER.get()==null){
            try{PilotStorage.cleanOrphans(getNoBackupFilesDir());}catch(Exception e){fatal=true;}
            if(!fatal&&!prefs.edit().remove("pending").remove("importPending").putString("lastOutcome","interrupted").putLong("cooldown_until",SystemClock.elapsedRealtime()+6_000L).commit()) fatal=true;
            if(fatal)PROCESS_FATAL.set(true);
        }
        fatal|=PROCESS_FATAL.get();
        cooldownUntil = Math.min(SystemClock.elapsedRealtime()+6_000L,prefs.getLong("cooldown_until",0L));
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true);
        LinearLayout layout=new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(getResources().getDisplayMetrics().density*20); layout.setPadding(pad,pad,pad,pad);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{layout.setPadding(pad+insets.getSystemWindowInsetLeft(),pad+insets.getSystemWindowInsetTop(),pad+insets.getSystemWindowInsetRight(),pad+insets.getSystemWindowInsetBottom());return insets.consumeSystemWindowInsets();});
        scroll.addView(layout); setContentView(scroll);
        TextView title=new TextView(this);title.setText("GYM.OS · KI-Labor");title.setTextSize(25);layout.addView(title);
        TextView warning=new TextView(this);warning.setText("Privater Debug-Test. Keine Trainingsdaten, kein Internetzugriff durch die App, kein automatischer Download. Wähle ausschließlich eine bereits lokal vorhandene Datei. Das kleine Modell wird nur manuell geprüft. Es muss mindestens 3 GiB freier physischer RAM verfügbar sein. Die Testantwort wird nicht angezeigt, gespeichert oder übertragen; der exakte Satzvergleich belegt keine allgemeine Antwortqualität.");warning.setTextSize(16);layout.addView(warning);
        consent=new CheckBox(this);consent.setText("Ich möchte diesen isolierten synthetischen Test bewusst ausführen.");layout.addView(consent);consent.setOnCheckedChangeListener((b,v)->refreshControls());
        addAction(layout,"Geprüfte Modelldatei auswählen",()->{if(!consent.isChecked()||busy())return; Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT);pick.addCategory(Intent.CATEGORY_OPENABLE);pick.setType("*/*");pick.putExtra(Intent.EXTRA_LOCAL_ONLY,true);picking=true;try{startActivityForResult(pick,PICK);}catch(ActivityNotFoundException e){picking=false;setStatus("Keine lokale Dateiauswahl verfügbar.");}});
        for(PilotSpec.Case c:PilotSpec.Case.values())addAction(layout,"Einmal testen: "+c.label,()->test(c));
        addSafeAction(layout,"Technischen Status aktualisieren",()->showResourceStatus());
        addSafeAction(layout,"Labormodell entfernen",()->new android.app.AlertDialog.Builder(this).setTitle("Nur Labormodell entfernen?").setMessage("Die normale Trainings-App und ihr Modell bleiben unverändert.").setNegativeButton("Abbrechen",null).setPositiveButton("Entfernen",(d,w)->{if(!busy())try{if(PilotStorage.model(getNoBackupFilesDir()).delete()||!PilotStorage.model(getNoBackupFilesDir()).exists())setStatus("Labormodell entfernt.");else setStatus("Datei konnte nicht entfernt werden.");}catch(Exception e){setStatus("Datei konnte nicht entfernt werden.");}}).show());
        cancel=new Button(this);cancel.setText("Abbrechen");layout.addView(cancel);cancel.setOnClickListener(v->cancelActive());
        status=new TextView(this);status.setTextSize(16);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);layout.addView(status);
        if(fatal)setStatus("Lokale Sicherheitsdaten konnten nicht wiederhergestellt werden. Das Labor bleibt gesperrt.");else if(interrupted)setStatus("Der letzte Vorgang war oder ist noch aktiv. Nur nach vollständigem Abschluss neu zustimmen.");else showResourceStatus();
        refreshControls();
        if(cooldown())main.postDelayed(()->{if(!destroyed)refreshControls();},6_000L);
        if(OWNER.get()!=null&&OWNER.get()!=this)waitForOwner();
    }
    private void addSafeAction(LinearLayout parent,String name,Runnable action){Button b=new Button(this);b.setText(name);parent.addView(b);safeActions.add(b);b.setOnClickListener(v->action.run());}
    private void addAction(LinearLayout parent,String name,Runnable action){Button b=new Button(this); b.setText(name);parent.addView(b);actions.add(b);b.setOnClickListener(v->action.run());}
    private int ownerChecks;
    private void waitForOwner(){if(destroyed)return;fatal|=PROCESS_FATAL.get();refreshControls();if(OWNER.get()!=null&&OWNER.get()!=this){if(++ownerChecks<60)main.postDelayed(this::waitForOwner,1000L);else setStatus("Ein vorheriger Vorgang ist noch aktiv. Labor bleibt bis zum Abschluss gesperrt.");}else if(fatal)setStatus("Lokaler Sicherheitsstatus nicht gespeichert. Labor gesperrt.");else showResourceStatus();}
    private boolean busy(){return importing||pending||OWNER.get()!=null;}
    private boolean cooldown(){return SystemClock.elapsedRealtime()<cooldownUntil;}
    private void refreshControls(){fatal|=PROCESS_FATAL.get();for(Button b:actions)b.setEnabled(!fatal&&!busy()&&!cooldown()&&consent!=null&&consent.isChecked());for(Button b:safeActions)b.setEnabled(!fatal&&!busy()&&!cooldown());if(cancel!=null)cancel.setEnabled(importing||pending);if(consent!=null)consent.setEnabled(!fatal&&!busy());}
    private void setStatus(String text){if(status!=null)status.setText(text);refreshControls();}
    private void showResourceStatus(){
        String block=PilotResources.check(this,false);boolean file=false;
        try{File f=PilotStorage.model(getNoBackupFilesDir());file=f.isFile()&&f.length()==PilotSpec.BYTES;}catch(Exception ignored){}
        String old=prefs.getString("lastOutcome",null);if(!OUTCOMES.contains(old))old="noch kein Test";
        setStatus("Vorprüfung: "+(block==null?"BEREIT":block)+"\nModelldatei: "+(file?"vorhanden (Hashprüfung im Worker bei jedem Test)":"nicht vorhanden")+"\nLetztes Ergebnis: "+old);
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode!=PICK)return; boolean wasPicking=picking; picking=false;
        if(!wasPicking||fatal||resultCode!=RESULT_OK||data==null||data.getData()==null||!consent.isChecked()||busy()||!OWNER.compareAndSet(null,this))return;
        if(!prefs.edit().putBoolean("importPending",true).commit()){fatal=true;PROCESS_FATAL.set(true);OWNER.compareAndSet(this,null);setStatus("Lokaler Sicherheitsstatus konnte nicht gespeichert werden.");return;}
        importing=true; final AtomicBoolean token=new AtomicBoolean();importCancel=token; final CancellationSignal signal=new CancellationSignal();importSignal=signal;setStatus("Datei wird lokal auf Größe und SHA-256 geprüft …");
        final android.net.Uri uri=data.getData(); // transient; never persisted or passed to the worker
        try{io.execute(()->{
            boolean ok=false;
            try{android.os.ParcelFileDescriptor descriptor=token.get()?null:getContentResolver().openFileDescriptor(uri,"r",signal);
                if(descriptor!=null)try(InputStream input=new android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor)){importStream=input;if(!token.get())ok=PilotStorage.importModel(getNoBackupFilesDir(),input,token);}
            }catch(Exception ignored){}finally{importSignal=null;importStream=null;}
            final boolean done=ok;final boolean saved=prefs.edit().remove("importPending").commit();if(!saved)PROCESS_FATAL.set(true);OWNER.compareAndSet(this,null);main.post(()->{if(destroyed)return;fatal|=!saved;importCancel=null;importing=false;setStatus(fatal?"Lokaler Sicherheitsstatus nicht gespeichert. Labor gesperrt.":done?"Hash und Größe stimmen. Das Labormodell ist bereit zur Vorprüfung.":"Import nicht übernommen. Ein bisheriges geprüftes Modell bleibt erhalten.");});
        });}catch(RejectedExecutionException e){if(!prefs.edit().remove("importPending").commit())PROCESS_FATAL.set(true);OWNER.compareAndSet(this,null);fatal|=PROCESS_FATAL.get();importSignal=null;importCancel=null;importing=false;setStatus("Import konnte nicht gestartet werden.");}
    }
    private void test(PilotSpec.Case c){
        if(fatal||busy()||cooldown()||!consent.isChecked())return;
        String block=PilotResources.check(this,false);if(block!=null){prefs.edit().putString("lastOutcome",block).apply();setStatus("Vorprüfung nicht bestanden: "+block);return;}
        try{File model=PilotStorage.model(getNoBackupFilesDir());if(!model.isFile()||model.length()!=PilotSpec.BYTES){setStatus("Bitte zuerst die passende Modelldatei importieren.");return;}}catch(Exception e){setStatus("Modelldatei nicht erreichbar.");return;}
        if(!OWNER.compareAndSet(null,this))return;
        if(!prefs.edit().putBoolean("pending",true).commit()){fatal=true;PROCESS_FATAL.set(true);OWNER.compareAndSet(this,null);setStatus("Lokaler Sicherheitsstatus konnte nicht gespeichert werden.");return;}
        pending=true;selected=c;requestId=UUID.randomUUID().toString();final String id=requestId;
        setStatus("Lokaler Einmaltest wird vorbereitet …\nErwarteter synthetischer Satz: "+c.canonical);
        main.postDelayed(expire,45_000L);
        connection=new ServiceConnection(){
            @Override public void onServiceConnected(ComponentName n,IBinder service){if(!pending||!id.equals(requestId))return;remote=new Messenger(service);Message m=Message.obtain(null,PilotSpec.GENERATE);Bundle b=new Bundle();b.putString("requestId",id);b.putString("modelId",PilotSpec.ID);b.putString("caseId",c.name());b.putBoolean("consent",true);m.setData(b);m.replyTo=inbound;try{remote.send(m);}catch(RemoteException|RuntimeException e){finishRequest("worker_died",null,true);}}
            @Override public void onServiceDisconnected(ComponentName n){if(pending&&id.equals(requestId))finishRequest("worker_died",null,false);}
            @Override public void onBindingDied(ComponentName n){if(pending&&id.equals(requestId))finishRequest("worker_died",null,false);}
            @Override public void onNullBinding(ComponentName n){if(pending&&id.equals(requestId))finishRequest("bind_failed",null,false);}
        };
        try{bound=bindService(new Intent(this,CompactPilotService.class),connection,Context.BIND_AUTO_CREATE);if(!bound)finishRequest("bind_failed",null,false);}catch(RuntimeException e){finishRequest("bind_failed",null,false);}
    }
    private boolean receive(Message msg){
        if(msg.what!=PilotSpec.RESULT||!pending)return false;
        try{Bundle b=msg.getData();if(!requestId.equals(b.getString("requestId"))||!PilotSpec.ID.equals(b.getString("modelId"))||!selected.name().equals(b.getString("caseId")))return false;
            String result=b.getString("status"); if(!OUTCOMES.contains(result)){finishRequest("protocol",null,true);return true;}
            String phase=b.getString("workerPhase"), verify=b.getString("verifyTime"), init=b.getString("initTime"), first=b.getString("firstTextTime"), total=b.getString("totalTime");
            long pss=b.getLong("sampledPssMiB",-1L);
            String meta=(PHASES.contains(phase)&&TIMES.contains(verify)&&TIMES.contains(init)&&TIMES.contains(first)&&TIMES.contains(total)&&pss>=-1&&pss<=16384&&(pss==-1||pss%128==0))?"\nPhase: "+phase+"\nPrüfung: "+verify+" · Start: "+init+" · Erster Text: "+first+" · Gesamt: "+total+"\nPSS-Stichproben (128 MiB gerundet): "+(pss<0?"unbekannt":pss+" MiB"):null;
            if(!PilotSpec.literalPassProtocol(result,phase,b.getString("workerDetail"),b.getBoolean("sawText"),b.getBoolean("sawThought"),meta!=null)){finishRequest("protocol",null,true);return true;}
            finishRequest(result,meta,false);return true;
        }catch(RuntimeException e){finishRequest("protocol",null,true);return true;}
    }
    private void finishRequest(String outcome,String typedMeta,boolean signalCancel){
        if(!pending)return;
        main.removeCallbacks(expire);
        if(signalCancel&&remote!=null){try{Message m=Message.obtain(null,PilotSpec.CANCEL);Bundle b=new Bundle();b.putString("requestId",requestId);m.setData(b);remote.send(m);}catch(RemoteException|RuntimeException ignored){}}
        pending=false;requestId=null;remote=null;selected=null;
        if(bound&&connection!=null){try{unbindService(connection);}catch(RuntimeException ignored){}}bound=false;connection=null;
        cooldownUntil=SystemClock.elapsedRealtime()+6_000L;
        if(!prefs.edit().remove("pending").putString("lastOutcome",OUTCOMES.contains(outcome)?outcome:"protocol").putLong("cooldown_until",cooldownUntil).commit()){fatal=true;PROCESS_FATAL.set(true);}
        OWNER.compareAndSet(this,null);
        setStatus((fatal?"Lokaler Sicherheitsstatus nicht gespeichert. Labor gesperrt.\n":"")+"Ergebnis: "+outcome+(typedMeta==null?"":typedMeta)+"\nKein Modelltext wird angezeigt. Kein automatischer Neuversuch.");
        main.postDelayed(()->{if(!destroyed)refreshControls();},6_000L);
    }
    private void cancelActive(){
        if(pending)finishRequest("cancelled",null,true);
        if(importing){AtomicBoolean token=importCancel;CancellationSignal signal=importSignal;InputStream stream=importStream;if(token!=null&&token.compareAndSet(false,true))new Thread(()->{try{if(signal!=null)signal.cancel();}finally{if(stream!=null)try{stream.close();}catch(IOException ignored){}}}).start();setStatus("Import wird beendet …");}
    }
    @Override protected void onResume(){super.onResume();if(status!=null)refreshControls();}
    @Override protected void onStop(){cancelActive();if(!picking&&consent!=null)consent.setChecked(false);super.onStop();}
    @Override protected void onDestroy(){cancelActive();destroyed=true;main.removeCallbacksAndMessages(null);io.shutdown();super.onDestroy();}
}
