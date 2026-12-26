package org.genesis.preview;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
public class SemanticIndexTest {
  static int count=0;
  static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);count++;System.out.println("PASS "+name);}
  interface Run {void go()throws Exception;}
  static boolean fails(Run r){try{r.go();return false;}catch(Exception e){return true;}}
  static float[] random(java.util.Random rnd,int dim){float[] r=new float[dim];for(int j=0;j<dim;j++)r[j]=(float)rnd.nextGaussian();return SemanticIndex.prepare(r,0);}
  static float[] mix(float[] a,float[] b,double part){float[] r=new float[a.length];double rest=Math.sqrt(1-part*part);for(int j=0;j<r.length;j++)r[j]=(float)(part*a[j]+rest*b[j]);return r;}
  static double cosine(float[] a,float[] b){double s=0,x=0,y=0;for(int j=0;j<a.length;j++){s+=(double)a[j]*b[j];x+=(double)a[j]*a[j];y+=(double)b[j]*b[j];}return s/Math.sqrt(x*y);}
  static double round(double v,int n){return Math.round(v*n)/(double)n;}
  static int id(JSONArray a,int i){return a.getJSONObject(i).getInt("id");}
  static double score(JSONArray a,int i){return a.getJSONObject(i).getDouble("score");}
  // float32 bits : float16 bits, produced by Python's struct 'e' (the format the vault stores).
  static final String REF="0x00000000:0x0000,0x80000000:0x8000,0x3f800000:0x3c00,0xbf800000:0xbc00,0x477fe000:0x7bff,0xc77fe000:0xfbff,0x38800000:0x0400,0x33800000:0x0001,0x33000000:0x0000,0x33000001:0x0001,0x322bcc77:0x0000,0x3dcccccd:0x2e66,0x3eaaaa9f:0x3555,0x477fef00:0x7bff,0xb830d5b8:0x82c3,0x3f742ffd:0x3ba1,0xbd9d8f90:0xacec,0x45672e17:0x6b39,0x3f71c026:0x3b8e,0xbf00b526:0xb806,0xc735fdff:0xf9b0,0x3f5e13f9:0x3af1,0xb54ccdb1:0x800d,0xc69e35a0:0xf4f2,0x3f39aedd:0x39cd,0x3568372b:0x000f,0x389e5ce3:0x04f3,0xb5135e06:0x8009,0xc6bc0553:0xf5e0,0x47124c15:0x7892,0x34ed8ee5:0x0007,0x351237e0:0x0009,0x456db684:0x6b6e,0x344c1595:0x0003,0x472c3a94:0x7962,0xc75e2714:0xfaf1,0x3e1e9de8:0x30f5,0xbe745ce0:0xb3a3,0x3f4dfa3c:0x3a70,0xbe934b16:0xb49a,0xbf03bd2e:0xb81e,0xbf497342:0xba4c,0xb53379c5:0x800b,0xb8245b4f:0x8291,0xbf1d4654:0xb8ea,0xb868b76c:0x83a3,0xb57ee265:0x8010,0x46c17eee:0x760c,0xbee97e44:0xb74c,0x45e450c6:0x6f23,0xb58637a0:0x8011,0xb4a07628:0x8005,0x38633afd:0x038d,0x3ee98baa:0x374c,0xb57cdf15:0x8010,0x3ec9413a:0x364a,0xc7363d35:0xf9b2,0xbed0d373:0xb687,0xb547d3e0:0x800c,0x4656945a:0x72b5,0xb88ec6ff:0x8476,0x38386f61:0x02e2,0xbea9e969:0xb54f,0x3898df1d:0x04c7,0x3f262103:0x3931,0xb8c21671:0x8611,0xb8c47313:0x8624,0x3f7bb45f:0x3bde,0xb52aa342:0x800b,0xb8845c3c:0x8423,0x34f994cd:0x0008,0x3f6e2ba9:0x3b71,0x475874c5:0x7ac4,0x37fc1645:0x01f8,0x358138ee:0x0010,0x37dff63c:0x01c0,0x381c0150:0x0270,0xc53608c5:0xe9b0,0xc66f8abb:0xf37c,0xb410ff7a:0x8002,0xc6b75007:0xf5bb,0x468f0cdf:0x7478,0x37f066c5:0x01e1,0x46888ccc:0x7444,0xc6376ad3:0xf1bb,0x35410d0c:0x000c,0xc64f769b:0xf27c,0x3f30d441:0x3987,0x38a84e3e:0x0542,0xc71b830c:0xf8dc,0xb4b860ad:0x8006,0xbd6ae821:0xab57,0x3e965f72:0x34b3,0x355f7c82:0x000e,0x3dd5eb80:0x2eaf,0x356b7274:0x000f,0xc7006f2f:0xf803,0x47503897:0x7a82,0xc6d26b95:0xf693,0xbf6185c0:0xbb0c,0xb3c7f1aa:0x8002,0xb694460a:0x804a,0xb57d5ce0:0x8010,0xbddff731:0xaf00,0x3474e941:0x0004,0xc7347b84:0xf9a4,0xc728fbd1:0xf948,0xb521eeca:0x800a,0xb4db7c9d:0x8007,0xbf76d571:0xbbb7,0xb4c1414b:0x8006,0x388dc001:0x046e,0xc71337c5:0xf89a,0x348591ad:0x0004,0xb84546cb:0x8315,0x351f34ee:0x000a,0xc75fe6b3:0xfaff,0x38746ecb:0x03d2,0x46eaf4c6:0x7758,0xbd07fb68:0xa840,0xbf1c286a:0xb8e1,0x473d5677:0x79eb,0xbf54d559:0xbaa7,0xb57f3e05:0x8010,0xbf717f55:0xbb8c,0x4741b642:0x7a0e,0x38634781:0x038d,0xb541eece:0x800c,0x388c1222:0x0461,0x38858585:0x042c,0x458b1540:0x6c59,0x3eba02d7:0x35d0,0x47183b92:0x78c2,0x47034bf8:0x781a,0x365195fb:0x0034,0x35466f63:0x000c,0xb8048c65:0x8212,0xb8b5e562:0x85af,0xb4a5ee88:0x8005,0xc6979a37:0xf4bd,0x389b33ac:0x04da,0x46e5397c:0x772a,0xb46eb327:0x8004,0xb6a475f7:0x8052,0xbf5a033f:0xbad0,0x463cac6a:0x71e5,0x4635c467:0x71ae,0x33d5e710:0x0002,0xc64661cc:0xf233,0x3f1a3868:0x38d2,0x34216ca0:0x0003,0x35673855:0x000e,0x3711b4b4:0x0092,0xb879b57b:0x83e7,0x34f2634d:0x0008,0xb574f402:0x800f,0xb5402033:0x800c,0x3d785a7d:0x2bc3,0xbe819aa5:0xb40d,0xb8768fa9:0x83da,0xb546a8c0:0x800c,0x3f3b3cf3:0x39da,0xc7480516:0xfa40,0xbf4d091b:0xba68";
  public static void main(String[] args)throws Exception{
    int pairs=0;boolean all=true;
    for(String p:REF.split(",")){String[] x=p.split(":");int f=(int)Long.parseLong(x[0].substring(2),16);int h=Integer.parseInt(x[1].substring(2),16);
      short got=SemanticIndex.toHalf(Float.intBitsToFloat(f));if((got&0xffff)!=h){all=false;System.out.println("mismatch "+p+" got "+Integer.toHexString(got&0xffff));}pairs++;}
    check(all&&pairs>100,"float16 rounding identical to Python for "+pairs+" values");
    boolean back=true;for(int h=0;h<0x10000;h++){if((h&0x7c00)==0x7c00)continue;float f=SemanticIndex.fromHalf((short)h);if((SemanticIndex.toHalf(f)&0xffff)!=h)back=false;}
    check(back,"every finite float16 survives a round trip");
    check(Float.isInfinite(SemanticIndex.fromHalf(SemanticIndex.toHalf(1e9f)))&&Float.isNaN(SemanticIndex.fromHalf(SemanticIndex.toHalf(Float.NaN))),"overflow and NaN keep their meaning");
    float[] v={0.5f,-0.25f,1.0f,0.0f,-0.0f,65504.0f,1e-7f,0.333333f,-2.5f,0.1f,0.2f,0.3f};
    check(SemanticIndex.encode(v).equals("ADgAtAA8AAAAgP97AgBVNQDBZi5mMs00"),"encoding identical to Python base64 float16");
    float[] d=SemanticIndex.decode("ADgAtAA8AAAAgP97AgBVNQDBZi5mMs00");
    check(d.length==12&&d[0]==0.5f&&d[5]==65504f&&Math.abs(d[7]-0.333251953125f)<1e-9,"decoding Python vectors");
    java.util.Random rnd=new java.util.Random(4);boolean b64=true;
    for(int n=8;n<40;n++){float[] r=new float[n];for(int i=0;i<n;i++)r[i]=(float)rnd.nextGaussian();String s=SemanticIndex.encode(r);
      byte[] raw=java.util.Base64.getDecoder().decode(s);if(raw.length!=2*n||!java.util.Arrays.equals(SemanticIndex.decode(s),SemanticIndex.decode(java.util.Base64.getEncoder().encodeToString(raw))))b64=false;}
    check(b64,"base64 codec matches the JDK for all padding lengths");
    check(fails(()->SemanticIndex.decode("A@AA"))&&fails(()->SemanticIndex.decode("AAA"))&&fails(()->SemanticIndex.decode(""))&&fails(()->SemanticIndex.decode("AA==")),"malformed vectors rejected");
    float[] p=SemanticIndex.prepare(new float[]{3,4,0,0,0,0,0,0,9,9},8);
    check(p.length==8&&Math.abs(p[0]-0.6f)<1e-6&&Math.abs(p[1]-0.8f)<1e-6,"truncate and normalize");
    check(SemanticIndex.prepare(new float[]{1,1,1,1,1,1,1,1,1,1},0).length==10,"dims 0 keeps the full vector");
    check(fails(()->SemanticIndex.prepare(new float[8],0))&&fails(()->SemanticIndex.prepare(new float[]{1,2,3},0))&&fails(()->SemanticIndex.prepare(new float[]{Float.NaN,1,1,1,1,1,1,1},0)),"invalid embeddings rejected");
    float[][] vecs=new float[50][];int[] ids=new int[50];SemanticIndex.Batch batch=new SemanticIndex.Batch();
    for(int i=0;i<50;i++){vecs[i]=random(rnd,16);ids[i]=100+i;batch.add(new JSONObject().put("id",ids[i]),vecs[i]);}
    SemanticIndex idx=batch.index();
    JSONArray top=idx.hits(vecs[7],5,-1f);
    check(top.length()==5&&id(top,0)==107&&score(top,0)>=0.9999,"exact note ranks first");
    boolean sorted=true;for(int i=1;i<top.length();i++)if(score(top,i)>score(top,i-1))sorted=false;check(sorted,"results ordered best first");
    double[] scores=new double[50];for(int i=0;i<50;i++)scores[i]=round(cosine(vecs[i],vecs[7]),10000);
    java.util.Arrays.sort(scores);check(Math.abs(score(top,4)-scores[45])<1.5e-4,"top-k equals a full sort");
    check(idx.hits(vecs[7],5,0.999f).length()==1,"similarity floor applied");
    check(idx.hits(new float[8],3,0f).length()==0,"wrong query size ignored");
    check(fails(()->{SemanticIndex.Batch b=new SemanticIndex.Batch();b.add(new JSONObject().put("id",1),new float[]{1,1,1,1,1,1,1,1});b.add(new JSONObject().put("id",2),new float[]{1,1,1,1,1,1,1,1,1});})
      &&fails(()->new SemanticIndex.Batch().add(new JSONObject().put("id",1),new float[4]))&&new SemanticIndex.Batch().index()==null,"inconsistent index rejected");

    // Update 78: every note, in blocks, and the owner's notes and her key facts find their place among thousands of others.
    int many=5000,dim=64;float[] question=random(rnd,dim);List<JSONObject> stored=new ArrayList<>();float[][] vector=new float[many+1][];
    for(int id=many;id>0;id--){float[] r=random(rnd,dim);boolean own=id%1000==1,fact=id%1000==2;double near=own?0.55:fact?0.6:id>4000?0.75:0;
      if(near>0)r=SemanticIndex.prepare(mix(question,r,near),0);
      vector[id]=SemanticIndex.decode(SemanticIndex.encode(r));JSONObject x=new JSONObject().put("id",id).put("v",SemanticIndex.encode(r));if(own)x.put("own",true);if(fact)x.put("fact",true);stored.add(x);}
    List<String> asked=new ArrayList<>();
    SemanticIndex.Source vault=r->{asked.add(r.toString());int before=r.optInt("before",Integer.MAX_VALUE),limit=r.getInt("limit");JSONArray items=new JSONArray();int last=0;boolean more=false;
      for(JSONObject x:stored){int id=x.getInt("id");if(id>=before)continue;if(items.length()==limit){more=true;break;}items.put(x);last=id;}
      JSONObject out=new JSONObject().put("dim",dim).put("items",items);return more?out.put("next",last):out;};
    SemanticIndex big=SemanticIndex.read("m",vault);
    check(big.ids.length==many&&big.ids[0]==many&&big.ids[many-1]==1&&asked.size()==13&&new JSONObject(asked.get(1)).getInt("before")==4601,"all "+many+" notes are read in "+asked.size()+" blocks");
    JSONArray found=big.hits(question,8,0.3f);int own=0,fact=0;double sum=0,squares=0;List<Double> each=new ArrayList<>();
    for(int i=0;i<found.length();i++){if(id(found,i)%1000==1)own++;if(id(found,i)%1000==2)fact++;}
    check(found.length()==18&&own==5&&fact==5,"eight of all notes and the owner's and her facts beside them, "+found.length()+" in all");
    for(int id=1;id<=many;id++)each.add(cosine(vector[id],question));java.util.Collections.sort(each);
    for(double s:each.subList(0,many-3)){sum+=s;squares+=s*s;}double mean=sum/(many-3),spread=Math.sqrt(squares/(many-3)-mean*mean);boolean lead=true;
    for(int i=0;i<found.length();i++)if(Math.abs(found.getJSONObject(i).getDouble("lead")-(cosine(vector[id(found,i)],question)-mean)/spread)>0.02)lead=false;
    check(lead&&!idx.hits(vecs[7],5,-1f).getJSONObject(0).has("lead"),"how far a hit stands out, from 100 notes on");
    check(SemanticIndex.read("m",r->new JSONObject().put("dim",0).put("items",new JSONArray()))==null&&SemanticIndex.read("m",r->new JSONObject().put("error","x"))==null,"nothing stored: words only");
    SemanticIndex.Batch late=new SemanticIndex.Batch();late.add(new JSONObject().put("id",many+1).put("own",true),question);late.add(new JSONObject().put("id",77),question);
    SemanticIndex grown=big.with(late);JSONArray now=grown.hits(question,2,0.9f);
    check(grown.ids.length==many+1&&now.length()==2&&id(now,0)+id(now,1)==many+1+77&&big.hits(question,2,0.9f).length()==0,"new notes and new wordings are worked in without reading everything again");
    check(grown.matches(many+1)&&!grown.matches(many)&&!big.matches(many-5),"deleted notes are noticed by their number");
    long memory=SemanticIndex.memory;SemanticIndex.memory=(2L*dim+24)*3000;SemanticIndex small=SemanticIndex.read("m",vault);asked.clear();
    check(small.ids.length==3000&&small.ids[2999]==2001&&small.matches(many)&&!small.matches(2999),"little memory: the newest notes, the others are still found by their words");
    SemanticIndex.Batch two=new SemanticIndex.Batch();two.add(new JSONObject().put("id",many+1),question);two.add(new JSONObject().put("id",4000),question);SemanticIndex next=small.with(two);int least=many;for(int i:next.ids)least=Math.min(least,i);
    check(next.ids.length==3000&&least==2002&&next.hits(question,8,0.95f).length()==2&&small.ids.length==3000&&small.hits(question,8,0.95f).length()==0,"a new note takes the place of the oldest one");SemanticIndex.memory=memory;
    check(SemanticIndex.room(512)>=20000&&SemanticIndex.room(4096)*(2L*4096+24)<=48L<<20,"room for "+SemanticIndex.room(512)+" notes with 512 numbers, at most 48 MB");
    System.out.println(count+" semantic index checks passed");
  }
}
