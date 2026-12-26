package org.genesis.preview;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.ModelDownloadListener;
import android.speech.RecognitionListener;
import android.speech.RecognitionSupport;
import android.speech.RecognitionSupportCallback;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Foreground-only speech coordinator. No recording files, no GENESIS network calls,
 * no cloud recognition fallback. Android speech providers are a separate trust boundary. */
final class VoiceController {
    interface Host {
        boolean available();
        void state(String message,boolean error);
        void transcript(String text);
        void voices(List<Voice> voices);
    }
    private final Activity activity;
    private final Host host;
    private final Handler main=new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private SpeechRecognizer recognizer;
    private EarsInput own;      // Update 78: her own ears, when they are installed
    private AudioManager.OnAudioFocusChangeListener focus;
    private Runnable deadline;
    private int epoch,part;
    private boolean neuralSpeech;
    private List<SpeechText.Segment> chunks;
    private float volume;
    VoiceController(Activity activity,Host host){this.activity=activity;this.host=host;}
    boolean running(){return tts!=null||recognizer!=null||own!=null;}
    boolean speaking(){return tts!=null&&chunks!=null;}
    private boolean valid(int token){return token==epoch&&host.available();}
    private void clearDeadline(){if(deadline!=null){main.removeCallbacks(deadline);deadline=null;}}
    private void timeout(int token,long ms,String reason){clearDeadline();deadline=()->{if(token==epoch){stop();if(host.available())host.state(reason,true);}};main.postDelayed(deadline,ms);}
    void stop(){
        epoch++;clearDeadline();chunks=null;part=0;neuralSpeech=false;
        EarsInput e=own;own=null;if(e!=null)e.cancel();
        SpeechRecognizer r=recognizer;recognizer=null;if(r!=null){try{r.cancel();}catch(RuntimeException ignored){}try{r.destroy();}catch(RuntimeException ignored){}}
        TextToSpeech t=tts;tts=null;if(t!=null){try{t.stop();}catch(RuntimeException ignored){}try{t.shutdown();}catch(RuntimeException ignored){}}
        AudioManager.OnAudioFocusChangeListener f=focus;focus=null;if(f!=null)try{AudioManager am=(AudioManager)activity.getSystemService(Context.AUDIO_SERVICE);if(am!=null)am.abandonAudioFocus(f);}catch(RuntimeException ignored){}
    }
    private void fail(int token,String message){if(token!=epoch)return;stop();if(host.available())host.state(message,true);}
    private boolean takeFocus(int token){
        AudioManager am=(AudioManager)activity.getSystemService(Context.AUDIO_SERVICE);if(am==null)return false;
        focus=change->{if(change<0)main.post(()->{if(token==epoch){stop();if(host.available())host.state("Voice interrupted by another audio session. Tap to resume.",true);}});};
        try{return am.requestAudioFocus(focus,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;}catch(RuntimeException e){return false;}
    }
    /** Owner choice (Update 30): also offer voices that need the internet (higher quality on many phones). */
    private volatile boolean networkVoices;
    void allowNetworkVoices(boolean allowed){networkVoices=allowed;}
    private boolean eligible(Voice v,String lang){return v!=null&&v.getLocale()!=null&&VoicePolicy.voiceAllowed(v.isNetworkConnectionRequired(),networkVoices,v.getFeatures()!=null&&v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED),v.getLocale().getLanguage(),lang);}
    private List<Voice> availableVoices(TextToSpeech t,String lang){
        List<Voice> result=new ArrayList<>();Set<Voice> all=t.getVoices();if(all!=null)for(Voice v:all)if(eligible(v,lang))result.add(v);
        result.sort(Comparator.comparingInt(Voice::getQuality).reversed().thenComparing(Voice::isNetworkConnectionRequired).thenComparingInt(Voice::getLatency).thenComparing(Voice::getName));return result;
    }
    static boolean trustedNeuralProvider(Activity a){
        if(Build.VERSION.SDK_INT<28)return false;
        try{return a.getPackageManager().hasSigningCertificate(NeuralVoicePolicy.ENGINE,NeuralVoicePolicy.certificate(),android.content.pm.PackageManager.CERT_INPUT_SHA256);}catch(RuntimeException e){return false;}
    }
    private void init(int token,String engine,java.util.function.Consumer<TextToSpeech> ready){
        boolean neural=NeuralVoicePolicy.ENGINE.equals(engine);
        if(neural&&!trustedNeuralProvider(activity)){fail(token,"Official signed Pocket TTS engine missing or signature unrecognized. Tap Voice → Set up / change voice. No fallback.");return;}

        timeout(token,15000,"Voice provider did not initialize. Check installed offline voice settings and retry.");
        TextToSpeech.OnInitListener listener=result->main.post(()->{
            if(!valid(token)){if(token==epoch)stop();return;}
            if(result!=TextToSpeech.SUCCESS||tts==null){fail(token,"Voice provider unavailable. Install or select an offline Android speech engine.");return;}
            clearDeadline();try{if(neural&&(!trustedNeuralProvider(activity)||!NeuralVoicePolicy.ENGINE.equals(tts.getDefaultEngine()))){fail(token,"Select the official Pocket TTS engine as Android preferred TTS provider. No fallback.");return;}ready.accept(tts);}catch(RuntimeException e){fail(token,"Voice provider could not complete the request. Check offline voice settings.");}
        });
        try{tts=engine==null||engine.isEmpty()?new TextToSpeech(activity,listener):new TextToSpeech(activity,listener,engine);}catch(RuntimeException e){fail(token,"Could not start the Android speech provider.");}
    }
    void listVoices(String lang,String engine){
        stop();if(!host.available())return;int token=epoch;host.state("Checking installed offline voices…",false);
        init(token,engine,t->{List<Voice> voices=availableVoices(t,lang);if(NeuralVoicePolicy.ENGINE.equals(engine))voices.removeIf(v->!NeuralVoicePolicy.idValid(v.getName()));stop();if(!host.available())return;if(voices.isEmpty())host.state("No installed offline "+lang+" voice. Install one in Android text-to-speech settings.",true);else{host.state("Select an installed voice.",false);host.voices(voices);}});
    }
    void speak(String text,String lang,String engine,String preferred,int rate,int pitch,int loudness){speak(text,lang,engine,preferred,rate,pitch,loudness,true,"",100);}
    /** Update 32: natural speech plan (pauses, spoken numbers, owner pronunciations); all sentences are queued at once
     *  so the engine prepares the next sentence while the current one plays, and pauses are exact silences. */
    void speak(String text,String lang,String engine,String preferred,int rate,int pitch,int loudness,boolean natural,String dictionary,int pausePercent){
        stop();if(!host.available())return;int token=epoch;
        if(text==null||text.trim().isEmpty()||text.length()>VoicePolicy.MAX_TEXT){host.state("No readable answer or speech text exceeds 24,000 characters.",true);return;}
        boolean neural=NeuralVoicePolicy.ENGINE.equals(engine);neuralSpeech=neural;
        if(neural&&!NeuralVoicePolicy.idValid(preferred)){host.state("Choose an exact reference voice in Voice → Set up / change voice first. No fallback.",true);return;}
        host.state(neural?"Preparing selected neural voice…":"Preparing offline device speech…",false);volume=VoicePolicy.bounded(loudness,0,100)/100f;
        init(token,engine,t->{
            List<Voice> all=availableVoices(t,lang);Voice chosen=null;
            if(preferred!=null&&!preferred.isEmpty()){for(Voice v:all)if(preferred.equals(v.getName())){chosen=v;break;}}
            else if(!all.isEmpty())chosen=all.get(0);
            if(chosen==null){fail(token,"Selected offline voice is unavailable. Choose another installed voice in Voice settings.");return;}
            if(t.setVoice(chosen)!=TextToSpeech.SUCCESS||!eligible(t.getVoice(),lang)||!chosen.getName().equals(t.getVoice().getName())){fail(token,Lang.t("The speech engine did not select the requested voice. Choose another voice in Voice settings.","Die Sprachausgabe hat die gewünschte Stimme nicht gewählt. Wähle eine andere Stimme in den Spracheinstellungen."));return;}
            if(t.setSpeechRate(VoicePolicy.bounded(rate,60,150)/100f)!=TextToSpeech.SUCCESS||t.setPitch(VoicePolicy.bounded(pitch,70,150)/100f)!=TextToSpeech.SUCCESS){fail(token,"Voice provider rejected speed or pitch. Select a different voice.");return;}
            t.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            int limit=Math.min(neural?500:1000,TextToSpeech.getMaxSpeechInputLength());
            List<SpeechText.Segment> planned=new ArrayList<>();
            try{
                if(natural)planned=SpeechText.segments(text,lang,SpeechText.dictionary(dictionary),pausePercent,limit,VoicePolicy.bounded(rate,60,150));
                else for(String c:VoicePolicy.chunks(text,limit))planned.add(new SpeechText.Segment(c,0));
            }catch(IllegalArgumentException e){fail(token,Lang.t("Nothing in this answer can be read aloud.","In dieser Antwort gibt es nichts zum Vorlesen."));return;}
            if(!takeFocus(token)){fail(token,"Audio is unavailable. Close competing audio or retry while GENESIS is foreground.");return;}
            final List<SpeechText.Segment> plan=planned;chunks=plan;part=0;
            final String last=utterance(token,plan.size()-1);
            int listenerResult=t.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                @Override public void onStart(String id){main.post(()->{int i=index(token,id);if(i>=0&&valid(token)){part=i;progress(token);}});}
                @Override public void onDone(String id){main.post(()->{if(token!=epoch)return;if(!host.available()){stop();return;}if(last.equals(id)){stop();host.state("Speech finished.",false);}else if(owned(token,id))progress(token);});}
                @Override public void onError(String id){main.post(()->{if(token==epoch&&owned(token,id))fail(token,"Offline speech playback failed. Check voice installation or retry.");});}
                @Override public void onStop(String id,boolean interrupted){main.post(()->{if(token==epoch&&owned(token,id))fail(token,"Speech stopped by the provider. Restart voice conversation or read aloud.");});}
            });
            if(listenerResult!=TextToSpeech.SUCCESS){fail(token,"Voice provider does not support playback callbacks.");return;}
            if(!providerTrusted(token))return;
            Bundle params=new Bundle();params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,volume);
            try{
                for(int i=0;i<plan.size();i++){
                    SpeechText.Segment g=plan.get(i);
                    // The rate is copied into each queued request, so every sentence keeps its own gentle tempo.
                    if(t.setSpeechRate(VoicePolicy.bounded(rate,60,150)*VoicePolicy.bounded(g.ratePercent,94,106)/10000f)!=TextToSpeech.SUCCESS){fail(token,"Voice provider rejected speed or pitch. Select a different voice.");return;}
                    if(t.speak(g.text,i==0?TextToSpeech.QUEUE_FLUSH:TextToSpeech.QUEUE_ADD,params,utterance(token,i))!=TextToSpeech.SUCCESS){fail(token,"Offline speech could not play this part.");return;}
                    if(g.pauseMs>0&&i<plan.size()-1&&t.playSilentUtterance(g.pauseMs,TextToSpeech.QUEUE_ADD,pause(token,i))!=TextToSpeech.SUCCESS){fail(token,"Offline speech could not add a pause.");return;}
                }
            }catch(RuntimeException e){fail(token,"Offline speech interrupted. Try another installed voice.");return;}
            progress(token);
        });
    }
    private String utterance(int token,int index){return "genesis-voice-"+token+"-"+index;}
    private String pause(int token,int index){return "genesis-pause-"+token+"-"+index;}
    private boolean owned(int token,String id){return id!=null&&(id.startsWith("genesis-voice-"+token+"-")||id.startsWith("genesis-pause-"+token+"-"));}
    private int index(int token,String id){String prefix="genesis-voice-"+token+"-";if(id==null||!id.startsWith(prefix))return -1;try{return Integer.parseInt(id.substring(prefix.length()));}catch(NumberFormatException e){return -1;}}
    private boolean providerTrusted(int token){
        if(!neuralSpeech)return true;
        try{if(!trustedNeuralProvider(activity)||tts==null||!NeuralVoicePolicy.ENGINE.equals(tts.getDefaultEngine())){fail(token,"Neural provider changed. Speech stopped; no fallback.");return false;}}catch(RuntimeException e){fail(token,"Neural provider check failed. Speech stopped; no fallback.");return false;}
        return true;
    }
    /** Every started sentence or pause renews the deadline; a stalled provider still ends after three minutes. */
    private void progress(int token){
        if(!valid(token)){if(token==epoch)stop();return;}
        if(chunks==null)return;
        if(!providerTrusted(token))return;
        host.state((neuralSpeech?"Neural voice · ":"Device voice · ")+(Math.min(part,chunks.size()-1)+1)+" / "+chunks.size(),false);
        timeout(token,180000,"Speech playback timed out. Retry or select a different offline voice.");
    }
    /** Speech becomes text on the phone itself: with her own ears (Update 78) or with the phone's recognizer. */
    static boolean recognitionAvailable(Activity a){return ownEars(a)||phoneRecognition(a);}
    static boolean ownEars(Activity a){try{return Ears.ready(a);}catch(RuntimeException e){return false;}}
    static boolean phoneRecognition(Activity a){try{return Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(a);}catch(RuntimeException e){return false;}}
    private Intent recognitionIntent(String tag){return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,tag).putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);}
    private String defaultTag(String lang){return "de".equals(lang)?"de-DE":"en-US";}
    // Explicit, foreground-only download request. Never reports a download as completed.
    void requestLanguage(String lang){
        stop();if(!host.available())return;int token=epoch;
        if(Build.VERSION.SDK_INT<33||!phoneRecognition(activity)){host.state("Language installation through GENESIS is unavailable. Use Android offline speech settings.",true);return;}
        try{recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(activity);Intent intent=recognitionIntent(defaultTag(lang));
            host.state("Checking language availability…",false);timeout(token,20000,"Language check timed out. Use Android offline speech settings.");
            recognizer.checkRecognitionSupport(intent,activity.getMainExecutor(),new RecognitionSupportCallback(){
                public void onSupportResult(RecognitionSupport support){if(!valid(token))return;
                    String installed=VoicePolicy.installedLocale(support.getInstalledOnDeviceLanguages(),lang);
                    if(!installed.isEmpty()){stop();host.state("Offline language installed: "+installed+". Tap Microphone.",false);return;}
                    String pending=VoicePolicy.installedLocale(support.getPendingOnDeviceLanguages(),lang);
                    if(!pending.isEmpty()){stop();host.state("Language download pending: "+pending+". Retry after installation.",false);return;}
                    String supported=VoicePolicy.installedLocale(support.getSupportedOnDeviceLanguages(),lang);
                    if(supported.isEmpty()){fail(token,"Provider does not list this offline language. Try Android offline speech settings or another provider.");return;}
                    try{
                        Intent download=recognitionIntent(supported);
                        if(Build.VERSION.SDK_INT>=34){host.state("Requesting offline model: "+supported,false);timeout(token,180000,"Language download status timed out. Android may continue installation; recheck later.");
                            recognizer.triggerModelDownload(download,activity.getMainExecutor(),new ModelDownloadListener(){
                                public void onProgress(int percent){if(valid(token))host.state("Language download · "+VoicePolicy.bounded(percent,0,100)+"%",false);}
                                public void onScheduled(){if(valid(token)){stop();host.state("Android scheduled the offline language. Recheck after installation.",false);}}
                                public void onSuccess(){if(valid(token)){stop();host.state("Android reports language ready: "+supported+". Tap Microphone.",false);}}
                                public void onError(int code){fail(token,"Language download status error ("+code+"). Recheck installation or use Android speech settings.");}
                            });
                        }else{recognizer.triggerModelDownload(download);clearDeadline();host.state("Language download requested: "+supported+". Android may require network or confirmation; recheck after installation.",false);main.postDelayed(()->{if(valid(token)){stop();host.state("Language request sent. Recheck installation before dictating.",false);}},2000);}
                    }catch(RuntimeException e){fail(token,"Provider could not request language download. Use Android offline speech settings.");}}
                public void onError(int code){fail(token,"Offline language check unavailable ("+code+"). Use Android offline speech settings.");}
            });
        }catch(RuntimeException e){fail(token,"Could not initialize offline language installation.");}
    }
    private void beginListening(int token,Intent intent,boolean system){if(!valid(token))return;host.state(system?Lang.t("Starting the phone's speech service…","Starte den Sprachdienst des Telefons…"):Lang.t("Starting on-device microphone…","Starte Mikrofon (auf dem Gerät)…"),false);timeout(token,45000,Lang.t("Microphone session timed out. Tap the microphone to try again.","Mikrofon-Zeit abgelaufen. Tippe erneut auf das Mikrofon."));try{recognizer.startListening(intent);}catch(RuntimeException e){fail(token,Lang.t("Microphone failed to start. Check the microphone permission.","Mikrofon konnte nicht starten. Prüfe die Mikrofon-Berechtigung."));}}
    /** The regular Android speech service (Google or Samsung). It may process audio online under its own terms. */
    static boolean systemRecognitionAvailable(Activity a){try{return SpeechRecognizer.isRecognitionAvailable(a);}catch(RuntimeException e){return false;}}
    private RecognitionListener listener(int token,String lang,boolean system,boolean fallback){
        return new RecognitionListener(){
            boolean heard;
            @Override public void onReadyForSpeech(Bundle p){if(valid(token))host.state(system?Lang.t("Listening (phone speech service)… Speak now.","Ich höre zu (Sprachdienst des Telefons)… Sprich jetzt."):Lang.t("Listening on device… Speak now.","Ich höre zu (auf dem Gerät)… Sprich jetzt."),false);}
            @Override public void onBeginningOfSpeech(){heard=true;if(valid(token))host.state(Lang.t("Speech detected · listening…","Sprache erkannt · höre zu…"),false);}
            @Override public void onRmsChanged(float rms){}
            @Override public void onBufferReceived(byte[] bytes){}
            @Override public void onEndOfSpeech(){if(valid(token))host.state(Lang.t("Recognizing speech…","Erkenne Sprache…"),false);}
            @Override public void onError(int code){
                // Language missing on the on-device recognizer: try the phone's regular speech service if the owner allowed it.
                if(!system&&fallback&&!heard&&VoicePolicy.languageError(code)&&valid(token)){startSystem(token,lang);return;}
                fail(token,recognitionError(code,system,fallback));}
            @Override public void onResults(Bundle b){if(!valid(token)){if(token==epoch)stop();return;}ArrayList<String> values=b==null?null:b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);String text=values==null||values.isEmpty()?"":values.get(0);stop();understood(text);}
            @Override public void onPartialResults(Bundle p){}
            @Override public void onEvent(int type,Bundle p){}
        };
    }
    private void startSystem(int token,String lang){
        SpeechRecognizer old=recognizer;recognizer=null;if(old!=null){try{old.cancel();}catch(RuntimeException ignored){}try{old.destroy();}catch(RuntimeException ignored){}}
        if(!systemRecognitionAvailable(activity)){fail(token,Lang.t("No speech service is available on this phone. Type instead, or use Whisper if online mode is on.","Auf diesem Telefon ist kein Sprachdienst verfügbar. Tippe stattdessen oder nutze Whisper, wenn der Online-Modus an ist."));return;}
        try{recognizer=SpeechRecognizer.createSpeechRecognizer(activity);recognizer.setRecognitionListener(listener(token,lang,true,false));beginListening(token,recognitionIntent(defaultTag(lang)),true);}
        catch(RuntimeException e){fail(token,Lang.t("The phone's speech service could not start.","Der Sprachdienst des Telefons konnte nicht starten."));}
    }
    /**
     * Microphone chain (Update 30): 1. on-device recognizer; 2. if the owner allowed it, the phone's regular
     * speech service when on-device recognition or its language is missing. Whisper is chosen by the app.
     * Update 78: with her own ears installed they come first; the rest of the chain is the way back when they cannot start.
     */
    void listen(String lang,boolean systemAllowed){
        stop();if(!host.available())return;int token=epoch;
        if(activity.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){host.state(Lang.t("Microphone permission required. Allow access and tap the microphone again.","Mikrofon-Berechtigung fehlt. Erlaube den Zugriff und tippe erneut auf das Mikrofon."),true);return;}
        if(ownEars(activity))listenOwn(token,lang,systemAllowed);else listenPhone(token,lang,systemAllowed);
    }
    /** The owner is finished before the pause (second tap, or the finger leaves the microphone). True when her own ears were listening; they write down what was said. */
    boolean finishListening(){EarsInput e=own;if(e==null)return false;e.finish();return true;}
    private void listenOwn(int token,String lang,boolean systemAllowed){
        host.state(Lang.t("Starting the microphone…","Starte das Mikrofon…"),false);timeout(token,20000,Lang.t("The microphone did not start. Tap it to try again.","Das Mikrofon ist nicht gestartet. Tippe erneut darauf."));
        own=new EarsInput(activity,lang,new EarsInput.Host(){
            @Override public void state(int what){
                if(!valid(token)){if(token==epoch)stop();return;}
                host.state(what==EarsInput.LISTENS?Lang.t("I am listening on the phone… Speak now.","Ich höre auf dem Handy zu… Sprich jetzt."):what==EarsInput.SPEAKS?Lang.t("I hear you. A short pause ends the message.","Ich höre dich. Eine kurze Pause beendet die Nachricht."):Lang.t("Writing it down…","Schreibe es auf…"),false);
                timeout(token,what==EarsInput.WRITES?120000:240000,Lang.t("Microphone session timed out. Tap the microphone to try again.","Mikrofon-Zeit abgelaufen. Tippe erneut auf das Mikrofon."));
            }
            @Override public void text(String text){if(!valid(token)){if(token==epoch)stop();return;}stop();understood(EarsRules.fits(text,VoicePolicy.MAX_DICTATION));}
            @Override public void failed(String message,boolean spoken){
                if(!valid(token)){if(token==epoch)stop();return;}
                own=null;clearDeadline();if(!spoken&&otherWay(systemAllowed))listenPhone(token,lang,systemAllowed);else fail(token,message);
            }
        });
        if(own.start())return;
        own=null;if(otherWay(systemAllowed))listenPhone(token,lang,systemAllowed);else fail(token,Lang.t("I am listening to a recording right now. Stop that first, then speak to me.","Ich höre gerade eine Aufnahme an. Beende das zuerst, dann sprich mit mir."));
    }
    /** The phone's own recogniser is another provider: it takes over only when the owner has agreed to it before. */
    private boolean otherWay(boolean systemAllowed){return phoneRecognition(activity)&&(systemAllowed||activity.getPreferences(Context.MODE_PRIVATE).getBoolean("microphone-offline-approved",false))||systemAllowed&&systemRecognitionAvailable(activity);}
    private void understood(String text){
        if(text==null||text.trim().isEmpty()){host.state(Lang.t("No words recognized. Try again.","Keine Wörter erkannt. Versuch es noch einmal."),true);return;}
        if(text.length()>VoicePolicy.MAX_DICTATION){host.state(Lang.t("Dictation is longer than the message limit. Speak a shorter message.","Das Diktat ist länger als eine Nachricht sein darf. Sprich eine kürzere Nachricht."),true);return;}
        host.transcript(text);
    }
    private void listenPhone(int token,String lang,boolean systemAllowed){
        if(!phoneRecognition(activity)){
            if(systemAllowed){startSystem(token,lang);return;}
            host.state(Lang.t("On-device speech recognition is not available. Allow the phone's speech service in Voice settings, or type your message.","Spracherkennung auf dem Gerät ist nicht verfügbar. Erlaube den Sprachdienst des Telefons in den Spracheinstellungen oder tippe deine Nachricht."),true);return;}
        try{
            recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(activity);
            recognizer.setRecognitionListener(listener(token,lang,false,systemAllowed));
            Intent intent=recognitionIntent(defaultTag(lang));
            if(Build.VERSION.SDK_INT>=33){host.state(Lang.t("Checking offline language…","Prüfe Offline-Sprache…"),false);timeout(token,15000,Lang.t("Offline language check timed out. Try again.","Prüfung der Offline-Sprache dauerte zu lange. Versuch es erneut."));
                recognizer.checkRecognitionSupport(intent,activity.getMainExecutor(),new RecognitionSupportCallback(){
                    public void onSupportResult(RecognitionSupport support){if(!valid(token))return;String tag=VoicePolicy.installedLocale(support.getInstalledOnDeviceLanguages(),lang);
                        if(!tag.isEmpty()){beginListening(token,recognitionIntent(tag),false);return;}
                        if(systemAllowed){startSystem(token,lang);return;}
                        if(!VoicePolicy.installedLocale(support.getPendingOnDeviceLanguages(),lang).isEmpty()){fail(token,Lang.t("Offline language installation pending. Retry after Android finishes.","Offline-Sprache wird noch installiert. Versuch es, wenn Android fertig ist."));return;}
                        fail(token,Lang.t("Offline "+lang+" language not installed. Open Voice → Voice settings to install it, or allow the phone's speech service.","Offline-Sprache "+lang+" ist nicht installiert. Installiere sie unter Stimme → Spracheinstellungen oder erlaube den Sprachdienst des Telefons."));}
                    public void onError(int code){if(valid(token))beginListening(token,intent,false);} // provider may not implement support query; still on-device
                });
            }else beginListening(token,intent,false);
        }catch(RuntimeException e){if(systemAllowed)startSystem(token,lang);else fail(token,Lang.t("On-device microphone failed to start. Check permissions and offline language support.","Mikrofon auf dem Gerät konnte nicht starten. Prüfe Berechtigungen und Offline-Sprache."));}
    }
    private static String recognitionError(int e,boolean system,boolean fallback){switch(e){
        case SpeechRecognizer.ERROR_AUDIO:return Lang.t("Microphone audio unavailable. Check that no other app is recording.","Kein Mikrofon-Ton. Prüfe, ob eine andere App aufnimmt.");
        case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:return Lang.t("Microphone access denied. Enable it in Android app permissions.","Mikrofon-Zugriff verweigert. Erlaube ihn in den Android-App-Berechtigungen.");
        case SpeechRecognizer.ERROR_NO_MATCH:case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:return Lang.t("No speech recognized. Tap the microphone and try again.","Keine Sprache erkannt. Tippe auf das Mikrofon und versuch es erneut.");
        case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:return Lang.t("The speech recognizer is busy. Wait a moment and retry.","Die Spracherkennung ist beschäftigt. Warte kurz und versuch es erneut.");
        case SpeechRecognizer.ERROR_NETWORK:case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:return Lang.t("The phone's speech service needs a network connection right now. Check the connection or type.","Der Sprachdienst des Telefons braucht gerade eine Internetverbindung. Prüfe die Verbindung oder tippe.");
        case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:return system?Lang.t("The phone's speech service does not support this language.","Der Sprachdienst des Telefons unterstützt diese Sprache nicht."):fallback?Lang.t("Offline language unavailable.","Offline-Sprache nicht verfügbar."):Lang.t("Offline recognition language unavailable. Install it in Voice settings or allow the phone's speech service.","Offline-Sprache nicht verfügbar. Installiere sie in den Spracheinstellungen oder erlaube den Sprachdienst des Telefons.");
        default:return (system?Lang.t("Phone speech service failed (","Sprachdienst des Telefons fehlgeschlagen ("):Lang.t("On-device recognition failed (","Erkennung auf dem Gerät fehlgeschlagen ("))+e+").";}}
}
