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
    /** The two messages the main window reacts to: she has finished speaking, and she heard no words. */
    static final String FINISHED="Speech finished.";
    static String silence(){return Lang.t("I did not hear any words. Tap the microphone and try again.","Ich habe keine Worte gehört. Tippe auf das Mikrofon und versuch es noch einmal.");}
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
        focus=change->{if(change<0)main.post(()->{if(token==epoch){stop();if(host.available())host.state(Lang.t("Another sound started, so I stopped.","Ein anderer Ton kam dazwischen, darum habe ich aufgehört."),true);}});};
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
        if(neural&&!trustedNeuralProvider(activity)){fail(token,Lang.t("Pocket TTS is missing on this phone, or its signature is not the official one.","Pocket TTS fehlt auf diesem Handy, oder die Signatur ist nicht die offizielle."));return;}
        timeout(token,15000,Lang.t("The speech output of your phone does not answer. Please try again.","Die Sprachausgabe deines Handys antwortet nicht. Versuch es bitte noch einmal."));
        TextToSpeech.OnInitListener listener=result->main.post(()->{
            if(!valid(token)){if(token==epoch)stop();return;}
            if(result!=TextToSpeech.SUCCESS||tts==null){fail(token,Lang.t("Your phone has no speech output that works. Choose one in Android's settings for text-to-speech.","Dein Handy hat keine Sprachausgabe, die geht. Wähle eine in Androids Einstellungen für Text-in-Sprache."));return;}
            clearDeadline();try{if(neural&&(!trustedNeuralProvider(activity)||!NeuralVoicePolicy.ENGINE.equals(tts.getDefaultEngine()))){fail(token,Lang.t("Choose Pocket TTS as the preferred speech output in Android's settings first.","Wähle zuerst Pocket TTS als bevorzugte Sprachausgabe in Androids Einstellungen."));return;}ready.accept(tts);}catch(RuntimeException e){fail(token,Lang.t("The speech output of your phone could not do this. Please try again.","Die Sprachausgabe deines Handys konnte das nicht. Versuch es bitte noch einmal."));}
        });
        try{tts=engine==null||engine.isEmpty()?new TextToSpeech(activity,listener):new TextToSpeech(activity,listener,engine);}catch(RuntimeException e){fail(token,Lang.t("The speech output of your phone did not start.","Die Sprachausgabe deines Handys ist nicht gestartet."));}
    }
    void listVoices(String lang,String engine){
        stop();if(!host.available())return;int token=epoch;host.state(Lang.t("I look for voices…","Ich suche nach Stimmen…"),false);
        init(token,engine,t->{List<Voice> voices=availableVoices(t,lang);if(NeuralVoicePolicy.ENGINE.equals(engine))voices.removeIf(v->!NeuralVoicePolicy.idValid(v.getName()));stop();if(!host.available())return;if(voices.isEmpty()&&NeuralVoicePolicy.ENGINE.equals(engine))host.state(Lang.t("Pocket TTS has no voice of yours for this language yet.","Pocket TTS hat noch keine Stimme von dir für diese Sprache."),true);else{host.state("",false);host.voices(voices);}});
    }
    void speak(String text,String lang,String engine,String preferred,int rate,int pitch,int loudness){speak(text,lang,engine,preferred,rate,pitch,loudness,true,"",100);}
    /** Update 32: natural speech plan (pauses, spoken numbers, owner pronunciations); all sentences are queued at once
     *  so the engine prepares the next sentence while the current one plays, and pauses are exact silences. */
    void speak(String text,String lang,String engine,String preferred,int rate,int pitch,int loudness,boolean natural,String dictionary,int pausePercent){
        stop();if(!host.available())return;int token=epoch;
        if(text==null||text.trim().isEmpty()||text.length()>VoicePolicy.MAX_TEXT){host.state(Lang.t("There is nothing to read aloud, or the text is too long.","Es gibt nichts vorzulesen, oder der Text ist zu lang."),true);return;}
        boolean neural=NeuralVoicePolicy.ENGINE.equals(engine);neuralSpeech=neural;
        if(neural&&!NeuralVoicePolicy.idValid(preferred)){host.state(Lang.t("Choose your reference voice in the voice laboratory first.","Wähle zuerst deine Referenzstimme im Stimmlabor."),true);return;}
        host.state(Lang.t("I prepare my voice…","Ich bereite meine Stimme vor…"),false);volume=VoicePolicy.bounded(loudness,0,100)/100f;
        init(token,engine,t->{
            List<Voice> all=availableVoices(t,lang);Voice chosen=null;
            if(preferred!=null&&!preferred.isEmpty()){for(Voice v:all)if(preferred.equals(v.getName())){chosen=v;break;}}
            // A phone voice that is gone (removed, or it needs the internet and that is off now) gives its place to the best one there is. The reference voice is never replaced.
            if(chosen==null&&!all.isEmpty()&&!(neural&&preferred!=null&&!preferred.isEmpty()))chosen=all.get(0);
            if(chosen==null){fail(token,neural?Lang.t("Your reference voice is not there any more. Choose it again in the voice laboratory.","Deine Referenzstimme ist nicht mehr da. Wähle sie im Stimmlabor neu."):Lang.t("Your phone has no voice for this language yet. This shows the way: Settings → Voice and conversation → My voice.","Dein Handy hat noch keine Stimme für diese Sprache. Den Weg zeigt: Einstellungen → Stimme und Gespräch → Meine Stimme."));return;}
            if(t.setVoice(chosen)!=TextToSpeech.SUCCESS||!eligible(t.getVoice(),lang)||!chosen.getName().equals(t.getVoice().getName())){fail(token,Lang.t("Your phone did not take this voice. Choose another one: Settings → Voice and conversation → My voice.","Dein Handy hat diese Stimme nicht angenommen. Wähle eine andere: Einstellungen → Stimme und Gespräch → Meine Stimme."));return;}
            if(t.setSpeechRate(VoicePolicy.bounded(rate,60,150)/100f)!=TextToSpeech.SUCCESS||t.setPitch(VoicePolicy.bounded(pitch,70,150)/100f)!=TextToSpeech.SUCCESS){fail(token,Lang.t("This voice does not take my speed or pitch. Choose another voice.","Diese Stimme nimmt mein Tempo oder meine Tonhöhe nicht an. Wähle eine andere Stimme."));return;}
            t.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            int limit=Math.min(neural?500:1000,TextToSpeech.getMaxSpeechInputLength());
            List<SpeechText.Segment> planned=new ArrayList<>();
            try{
                if(natural)planned=SpeechText.segments(text,lang,SpeechText.dictionary(dictionary),pausePercent,limit,VoicePolicy.bounded(rate,60,150));
                else for(String c:VoicePolicy.chunks(text,limit))planned.add(new SpeechText.Segment(c,0));
            }catch(IllegalArgumentException e){fail(token,Lang.t("Nothing in this answer can be read aloud.","In dieser Antwort gibt es nichts zum Vorlesen."));return;}
            if(!takeFocus(token)){fail(token,Lang.t("Another app uses the sound right now. Please try again.","Eine andere App benutzt gerade den Ton. Versuch es bitte noch einmal."));return;}
            final List<SpeechText.Segment> plan=planned;chunks=plan;part=0;
            final String last=utterance(token,plan.size()-1);
            int listenerResult=t.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                @Override public void onStart(String id){main.post(()->{int i=index(token,id);if(i>=0&&valid(token)){part=i;progress(token);}});}
                @Override public void onDone(String id){main.post(()->{if(token!=epoch)return;if(!host.available()){stop();return;}if(last.equals(id)){stop();host.state(FINISHED,false);}else if(owned(token,id))progress(token);});}
                @Override public void onError(String id){main.post(()->{if(token==epoch&&owned(token,id))fail(token,Lang.t("Reading aloud did not work. Please try again or choose another voice.","Das Vorlesen hat nicht geklappt. Versuch es noch einmal oder wähle eine andere Stimme."));});}
                @Override public void onStop(String id,boolean interrupted){main.post(()->{if(token==epoch&&owned(token,id))fail(token,Lang.t("Your phone stopped my voice. Please start it again.","Dein Handy hat meine Stimme angehalten. Starte sie bitte neu."));});}
            });
            if(listenerResult!=TextToSpeech.SUCCESS){fail(token,Lang.t("The speech output of your phone could not do this. Please try again.","Die Sprachausgabe deines Handys konnte das nicht. Versuch es bitte noch einmal."));return;}
            if(!providerTrusted(token))return;
            Bundle params=new Bundle();params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,volume);
            try{
                for(int i=0;i<plan.size();i++){
                    SpeechText.Segment g=plan.get(i);
                    // The rate is copied into each queued request, so every sentence keeps its own gentle tempo.
                    if(t.setSpeechRate(VoicePolicy.bounded(rate,60,150)*VoicePolicy.bounded(g.ratePercent,94,106)/10000f)!=TextToSpeech.SUCCESS){fail(token,Lang.t("This voice does not take my speed or pitch. Choose another voice.","Diese Stimme nimmt mein Tempo oder meine Tonhöhe nicht an. Wähle eine andere Stimme."));return;}
                    if(t.speak(g.text,i==0?TextToSpeech.QUEUE_FLUSH:TextToSpeech.QUEUE_ADD,params,utterance(token,i))!=TextToSpeech.SUCCESS){fail(token,Lang.t("Reading aloud did not work. Please try again or choose another voice.","Das Vorlesen hat nicht geklappt. Versuch es noch einmal oder wähle eine andere Stimme."));return;}
                    if(g.pauseMs>0&&i<plan.size()-1&&t.playSilentUtterance(g.pauseMs,TextToSpeech.QUEUE_ADD,pause(token,i))!=TextToSpeech.SUCCESS){fail(token,Lang.t("Reading aloud did not work. Please try again or choose another voice.","Das Vorlesen hat nicht geklappt. Versuch es noch einmal oder wähle eine andere Stimme."));return;}
                }
            }catch(RuntimeException e){fail(token,Lang.t("Reading aloud did not work. Please try again or choose another voice.","Das Vorlesen hat nicht geklappt. Versuch es noch einmal oder wähle eine andere Stimme."));return;}
            progress(token);
        });
    }
    private String utterance(int token,int index){return "genesis-voice-"+token+"-"+index;}
    private String pause(int token,int index){return "genesis-pause-"+token+"-"+index;}
    private boolean owned(int token,String id){return id!=null&&(id.startsWith("genesis-voice-"+token+"-")||id.startsWith("genesis-pause-"+token+"-"));}
    private int index(int token,String id){String prefix="genesis-voice-"+token+"-";if(id==null||!id.startsWith(prefix))return -1;try{return Integer.parseInt(id.substring(prefix.length()));}catch(NumberFormatException e){return -1;}}
    private boolean providerTrusted(int token){
        if(!neuralSpeech)return true;
        try{if(!trustedNeuralProvider(activity)||tts==null||!NeuralVoicePolicy.ENGINE.equals(tts.getDefaultEngine())){fail(token,Lang.t("Pocket TTS changed, so I stopped.","Pocket TTS hat sich geändert, darum habe ich aufgehört."));return false;}}catch(RuntimeException e){fail(token,Lang.t("Pocket TTS changed, so I stopped.","Pocket TTS hat sich geändert, darum habe ich aufgehört."));return false;}
        return true;
    }
    /** Every started sentence or pause renews the deadline; a stalled provider still ends after three minutes. */
    private void progress(int token){
        if(!valid(token)){if(token==epoch)stop();return;}
        if(chunks==null)return;
        if(!providerTrusted(token))return;
        host.state(Lang.t("I read aloud · ","Ich lese vor · ")+(Math.min(part,chunks.size()-1)+1)+" / "+chunks.size(),false);
        timeout(token,180000,Lang.t("My voice got stuck. Please try again.","Meine Stimme ist hängen geblieben. Versuch es bitte noch einmal."));
    }
    /** Speech becomes text on the phone itself: with her own ears (Update 78) or with the phone's recognizer. */
    static boolean recognitionAvailable(Activity a){return ownEars(a)||phoneRecognition(a);}
    static boolean ownEars(Activity a){try{return Ears.ready(a);}catch(RuntimeException e){return false;}}
    static boolean phoneRecognition(Activity a){try{return Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(a);}catch(RuntimeException e){return false;}}
    private Intent recognitionIntent(String tag){return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,tag).putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);}
    private String defaultTag(String lang){return "de".equals(lang)?"de-DE":"en-US";}
    /** "German" for de-DE, in the language of Gen. */
    private static String named(String tag){return java.util.Locale.forLanguageTag(tag).getDisplayLanguage(Lang.german()?java.util.Locale.GERMAN:java.util.Locale.ENGLISH);}
    // Explicit, foreground-only download request. Only Android says when a language is ready. A message that ends with "…" or "%" is not the last one.
    void requestLanguage(String lang){
        stop();if(!host.available())return;int token=epoch;
        if(Build.VERSION.SDK_INT<33||!phoneRecognition(activity)){host.state(Lang.t("Your phone cannot load the language for me. Android's settings for speech recognition can do it.","Dein Handy kann die Sprache nicht für mich laden. Androids Einstellungen für die Spracherkennung können es."),true);return;}
        try{recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(activity);Intent intent=recognitionIntent(defaultTag(lang));
            host.state(Lang.t("I check the language…","Ich prüfe die Sprache…"),false);timeout(token,20000,Lang.t("The recognition of your phone does not answer. Please try again later.","Die Erkennung deines Handys antwortet nicht. Versuch es bitte später noch einmal."));
            recognizer.checkRecognitionSupport(intent,activity.getMainExecutor(),new RecognitionSupportCallback(){
                public void onSupportResult(RecognitionSupport support){if(!valid(token))return;
                    String installed=VoicePolicy.installedLocale(support.getInstalledOnDeviceLanguages(),lang);
                    if(!installed.isEmpty()){stop();host.state(Lang.t("It is on your phone: ","Sie ist auf deinem Handy: ")+named(installed),false);return;}
                    String pending=VoicePolicy.installedLocale(support.getPendingOnDeviceLanguages(),lang);
                    if(!pending.isEmpty()){stop();host.state(Lang.t("Android loads it already: ","Android lädt sie schon: ")+named(pending),false);return;}
                    String supported=VoicePolicy.installedLocale(support.getSupportedOnDeviceLanguages(),lang);
                    if(supported.isEmpty()){fail(token,Lang.t("The recognition of your phone does not offer this language.","Die Erkennung deines Handys bietet diese Sprache nicht an."));return;}
                    try{
                        Intent download=recognitionIntent(supported);
                        if(Build.VERSION.SDK_INT>=34){host.state(Lang.t("Android loads the language…","Android lädt die Sprache…"),false);timeout(token,180000,Lang.t("It takes long. Android may go on by itself. Look again later.","Es dauert lange. Vielleicht macht Android allein weiter. Sieh später noch einmal nach."));
                            recognizer.triggerModelDownload(download,activity.getMainExecutor(),new ModelDownloadListener(){
                                public void onProgress(int percent){if(valid(token))host.state(Lang.t("Android loads the language · ","Android lädt die Sprache · ")+VoicePolicy.bounded(percent,0,100)+"%",false);}
                                public void onScheduled(){if(valid(token)){stop();host.state(Lang.t("Android loads the language later by itself.","Android lädt die Sprache später von selbst."),false);}}
                                public void onSuccess(){if(valid(token)){stop();host.state(Lang.t("It is ready: ","Sie ist bereit: ")+named(supported),false);}}
                                public void onError(int code){fail(token,Lang.t("Android could not load the language (error ","Android konnte die Sprache nicht laden (Fehler ")+code+").");}
                            });
                        }else{recognizer.triggerModelDownload(download);clearDeadline();host.state(Lang.t("I ask Android for the language…","Ich bitte Android um die Sprache…"),false);main.postDelayed(()->{if(valid(token)){stop();host.state(Lang.t("Android loads the language now. Look here again in a few minutes.","Android lädt die Sprache jetzt. Sieh in ein paar Minuten noch einmal nach."),false);}},2000);}
                    }catch(RuntimeException e){fail(token,Lang.t("Android did not take my request for the language.","Android hat meine Bitte um die Sprache nicht angenommen."));}}
                public void onError(int code){fail(token,Lang.t("Your phone could not check the language (error ","Dein Handy konnte die Sprache nicht prüfen (Fehler ")+code+").");}
            });
        }catch(RuntimeException e){fail(token,Lang.t("The recognition of your phone did not start.","Die Erkennung deines Handys ist nicht gestartet."));}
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
        if(text==null||text.trim().isEmpty()){host.state(silence(),true);return;}
        if(text.length()>VoicePolicy.MAX_DICTATION){host.state(Lang.t("Dictation is longer than the message limit. Speak a shorter message.","Das Diktat ist länger als eine Nachricht sein darf. Sprich eine kürzere Nachricht."),true);return;}
        host.transcript(text);
    }
    private void listenPhone(int token,String lang,boolean systemAllowed){
        if(!phoneRecognition(activity)){
            if(systemAllowed){startSystem(token,lang);return;}
            host.state(Lang.t("I cannot hear you yet. This shows the ways: Settings → Voice and conversation → How I listen.","Ich kann dich noch nicht hören. Die Wege zeigt: Einstellungen → Stimme und Gespräch → Wie ich zuhöre."),true);return;}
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
                        fail(token,Lang.t("Your phone does not understand this language without the internet yet. This shows the ways: Settings → Voice and conversation → How I listen.","Dein Handy versteht diese Sprache ohne Internet noch nicht. Die Wege zeigt: Einstellungen → Stimme und Gespräch → Wie ich zuhöre."));}
                    public void onError(int code){if(valid(token))beginListening(token,intent,false);} // provider may not implement support query; still on-device
                });
            }else beginListening(token,intent,false);
        }catch(RuntimeException e){if(systemAllowed)startSystem(token,lang);else fail(token,Lang.t("On-device microphone failed to start. Check permissions and offline language support.","Mikrofon auf dem Gerät konnte nicht starten. Prüfe Berechtigungen und Offline-Sprache."));}
    }
    private static String recognitionError(int e,boolean system,boolean fallback){switch(e){
        case SpeechRecognizer.ERROR_AUDIO:return Lang.t("Microphone audio unavailable. Check that no other app is recording.","Kein Mikrofon-Ton. Prüfe, ob eine andere App aufnimmt.");
        case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:return Lang.t("Microphone access denied. Enable it in Android app permissions.","Mikrofon-Zugriff verweigert. Erlaube ihn in den Android-App-Berechtigungen.");
        case SpeechRecognizer.ERROR_NO_MATCH:case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:return silence();
        case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:return Lang.t("The speech recognizer is busy. Wait a moment and retry.","Die Spracherkennung ist beschäftigt. Warte kurz und versuch es erneut.");
        case SpeechRecognizer.ERROR_NETWORK:case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:return Lang.t("The phone's speech service needs a network connection right now. Check the connection or type.","Der Sprachdienst des Telefons braucht gerade eine Internetverbindung. Prüfe die Verbindung oder tippe.");
        case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:return system?Lang.t("The phone's speech service does not support this language.","Der Sprachdienst des Telefons unterstützt diese Sprache nicht."):fallback?Lang.t("Offline language unavailable.","Offline-Sprache nicht verfügbar."):Lang.t("Your phone does not understand this language without the internet yet. This shows the ways: Settings → Voice and conversation → How I listen.","Dein Handy versteht diese Sprache ohne Internet noch nicht. Die Wege zeigt: Einstellungen → Stimme und Gespräch → Wie ich zuhöre.");
        default:return (system?Lang.t("Phone speech service failed (","Sprachdienst des Telefons fehlgeschlagen ("):Lang.t("On-device recognition failed (","Erkennung auf dem Gerät fehlgeschlagen ("))+e+").";}}
}
