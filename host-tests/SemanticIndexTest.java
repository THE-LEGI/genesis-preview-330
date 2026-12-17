package org.genesis.preview;
public class SemanticIndexTest {
  static int count=0;
  static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);count++;System.out.println("PASS "+name);}
  interface Run {void go()throws Exception;}
  static boolean fails(Run r){try{r.go();return false;}catch(Exception e){return true;}}
  // float32 bits : float16 bits, produced by Python's struct 'e' (the format the vault stores).
  static final String REF="0x00000000:0x0000,0x80000000:0x8000,0x3f800000:0x3c00,0xbf800000:0xbc00,0x477fe000:0x7bff,0xc77fe000:0xfbff,0x38800000:0x0400,0x33800000:0x0001,0x33000000:0x0000,0x33000001:0x0001,0x322bcc77:0x0000,0x3dcccccd:0x2e66,0x3eaaaa9f:0x3555,0x477fef00:0x7bff,0xb830d5b8:0x82c3,0x3f742ffd:0x3ba1,0xbd9d8f90:0xacec,0x45672e17:0x6b39,0x3f71c026:0x3b8e,0xbf00b526:0xb806,0xc735fdff:0xf9b0,0x3f5e13f9:0x3af1,0xb54ccdb1:0x800d,0xc69e35a0:0xf4f2,0x3f39aedd:0x39cd,0x3568372b:0x000f,0x389e5ce3:0x04f3,0xb5135e06:0x8009,0xc6bc0553:0xf5e0,0x47124c15:0x7892,0x34ed8ee5:0x0007,0x351237e0:0x0009,0x456db684:0x6b6e,0x344c1595:0x0003,0x472c3a94:0x7962,0xc75e2714:0xfaf1,0x3e1e9de8:0x30f5,0xbe745ce0:0xb3a3,0x3f4dfa3c:0x3a70,0xbe934b16:0xb49a,0xbf03bd2e:0xb81e,0xbf497342:0xba4c,0xb53379c5:0x800b,0xb8245b4f:0x8291,0xbf1d4654:0xb8ea,0xb868b76c:0x83a3,0xb57ee265:0x8010,0x46c17eee:0x760c,0xbee97e44:0xb74c,0x45e450c6:0x6f23,0xb58637a0:0x8011,0xb4a07628:0x8005,0x38633afd:0x038d,0x3ee98baa:0x374c,0xb57cdf15:0x8010,0x3ec9413a:0x364a,0xc7363d35:0xf9b2,0xbed0d373:0xb687,0xb547d3e0:0x800c,0x4656945a:0x72b5,0xb88ec6ff:0x8476,0x38386f61:0x02e2,0xbea9e969:0xb54f,0x3898df1d:0x04c7,0x3f262103:0x3931,0xb8c21671:0x8611,0xb8c47313:0x8624,0x3f7bb45f:0x3bde,0xb52aa342:0x800b,0xb8845c3c:0x8423,0x34f994cd:0x0008,0x3f6e2ba9:0x3b71,0x475874c5:0x7ac4,0x37fc1645:0x01f8,0x358138ee:0x0010,0x37dff63c:0x01c0,0x381c0150:0x0270,0xc53608c5:0xe9b0,0xc66f8abb:0xf37c,0xb410ff7a:0x8002,0xc6b75007:0xf5bb,0x468f0cdf:0x7478,0x37f066c5:0x01e1,0x46888ccc:0x7444,0xc6376ad3:0xf1bb,0x35410d0c:0x000c,0xc64f769b:0xf27c,0x3f30d441:0x3987,0x38a84e3e:0x0542,0xc71b830c:0xf8dc,0xb4b860ad:0x8006,0xbd6ae821:0xab57,0x3e965f72:0x34b3,0x355f7c82:0x000e,0x3dd5eb80:0x2eaf,0x356b7274:0x000f,0xc7006f2f:0xf803,0x47503897:0x7a82,0xc6d26b95:0xf693,0xbf6185c0:0xbb0c,0xb3c7f1aa:0x8002,0xb694460a:0x804a,0xb57d5ce0:0x8010,0xbddff731:0xaf00,0x3474e941:0x0004,0xc7347b84:0xf9a4,0xc728fbd1:0xf948,0xb521eeca:0x800a,0xb4db7c9d:0x8007,0xbf76d571:0xbbb7,0xb4c1414b:0x8006,0x388dc001:0x046e,0xc71337c5:0xf89a,0x348591ad:0x0004,0xb84546cb:0x8315,0x351f34ee:0x000a,0xc75fe6b3:0xfaff,0x38746ecb:0x03d2,0x46eaf4c6:0x7758,0xbd07fb68:0xa840,0xbf1c286a:0xb8e1,0x473d5677:0x79eb,0xbf54d559:0xbaa7,0xb57f3e05:0x8010,0xbf717f55:0xbb8c,0x4741b642:0x7a0e,0x38634781:0x038d,0xb541eece:0x800c,0x388c1222:0x0461,0x38858585:0x042c,0x458b1540:0x6c59,0x3eba02d7:0x35d0,0x47183b92:0x78c2,0x47034bf8:0x781a,0x365195fb:0x0034,0x35466f63:0x000c,0xb8048c65:0x8212,0xb8b5e562:0x85af,0xb4a5ee88:0x8005,0xc6979a37:0xf4bd,0x389b33ac:0x04da,0x46e5397c:0x772a,0xb46eb327:0x8004,0xb6a475f7:0x8052,0xbf5a033f:0xbad0,0x463cac6a:0x71e5,0x4635c467:0x71ae,0x33d5e710:0x0002,0xc64661cc:0xf233,0x3f1a3868:0x38d2,0x34216ca0:0x0003,0x35673855:0x000e,0x3711b4b4:0x0092,0xb879b57b:0x83e7,0x34f2634d:0x0008,0xb574f402:0x800f,0xb5402033:0x800c,0x3d785a7d:0x2bc3,0xbe819aa5:0xb40d,0xb8768fa9:0x83da,0xb546a8c0:0x800c,0x3f3b3cf3:0x39da,0xc7480516:0xfa40,0xbf4d091b:0xba68";
  public static void main(String[] args){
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
    float[][] vecs=new float[50][];int[] ids=new int[50];
    for(int i=0;i<50;i++){float[] r=new float[16];for(int j=0;j<16;j++)r[j]=(float)rnd.nextGaussian();vecs[i]=SemanticIndex.prepare(r,0);ids[i]=100+i;}
    SemanticIndex idx=new SemanticIndex(16,ids,vecs);
    int[][] top=idx.top(vecs[7],5,-1f);
    check(top.length==5&&top[0][0]==107&&top[0][1]>=9999,"exact note ranks first");
    boolean sorted=true;for(int i=1;i<top.length;i++)if(top[i][1]>top[i-1][1])sorted=false;check(sorted,"results ordered best first");
    int[] scores=new int[50];for(int i=0;i<50;i++){float s=0;for(int j=0;j<16;j++)s+=vecs[i][j]*vecs[7][j];scores[i]=Math.round(s*10000);}
    java.util.Arrays.sort(scores);check(top[4][1]==scores[45],"top-k equals a full sort");
    check(idx.top(vecs[7],5,0.999f).length==1,"similarity floor applied");
    check(idx.top(new float[8],3,0f).length==0,"wrong query size ignored");
    check(fails(()->new SemanticIndex(16,new int[]{1},new float[][]{new float[8]}))&&fails(()->new SemanticIndex(4,new int[0],new float[0][])),"inconsistent index rejected");
    System.out.println(count+" semantic index checks passed");
  }
}
