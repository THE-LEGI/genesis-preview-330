package org.genesis.preview;
public final class AutomaticUpdatePolicyTest {
  static int n=0;
  static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);n++;}
  public static void main(String[] args){
    Lang.set("en","en");
    String hash="a".repeat(64),other="b".repeat(64),commit="c".repeat(40);
    check(AutomaticUpdatePolicy.compatible(90000,90000,90001,hash,other),"matching base accepted");
    check(!AutomaticUpdatePolicy.compatible(90000,80000,90001,hash,other),"old base rejected");
    check(!AutomaticUpdatePolicy.compatible(90000,90001,90002,hash,other),"future base rejected");
    check(!AutomaticUpdatePolicy.compatible(90000,90000,90000,hash,other),"same version rejected");
    check(!AutomaticUpdatePolicy.compatible(90000,90000,90001,hash,hash),"duplicate blocked");
    check(!AutomaticUpdatePolicy.compatible(0,0,1,hash,other),"unknown install rejected");
    check(AutomaticUpdatePolicy.approvedRelease(90000,90001,90001),"exact pending release");
    check(!AutomaticUpdatePolicy.approvedRelease(90000,90001,90002),"unapproved newer release rejected");
    check(!AutomaticUpdatePolicy.approvedRelease(90000,90001,90000),"old release rejected");
    check(AutomaticUpdatePolicy.approvedRelease(90000,0,90001),"manual release path unaffected");
    check(AutomaticUpdatePolicy.matchCommit(commit,commit),"exact commit");
    check(!AutomaticUpdatePolicy.matchCommit(commit,"d".repeat(40)),"different commit");
    check(!AutomaticUpdatePolicy.matchCommit("",""),"invalid commit");
    check(AutomaticUpdatePolicy.folderName("primary:Download/GENESIS Updates"),"dedicated folder");
    check(AutomaticUpdatePolicy.folderName("1234-5678:GENESIS Updates"),"SD folder");
    check(!AutomaticUpdatePolicy.folderName("primary:Download"),"whole Downloads not accepted");
    check(!AutomaticUpdatePolicy.folderName("primary:"),"root not accepted");
    check(AutomaticUpdatePolicy.completeFile(100,200,1000,22000),"stable file");
    check(!AutomaticUpdatePolicy.completeFile(100,200,1000,2000),"recently written file delayed");
    check(!AutomaticUpdatePolicy.completeFile(0,200,0,22000),"empty file");
    check(!AutomaticUpdatePolicy.completeFile(201,200,0,22000),"oversized file");
    check(AutomaticUpdatePolicy.canCheckRelease(false,false,"",""),"unavailable run status permits exact signed release check");
    check(AutomaticUpdatePolicy.canCheckRelease(true,false,"",""),"not-yet-listed run permits exact signed release check");
    check(AutomaticUpdatePolicy.canCheckRelease(true,false,"completed","success"),"successful run permits signed release check");
    check(!AutomaticUpdatePolicy.canCheckRelease(true,true,"completed","failure"),"failed run blocks release check");
    check(!AutomaticUpdatePolicy.canCheckRelease(true,false,"in_progress",""),"running build not ready");
    check(!AutomaticUpdatePolicy.canCheckRelease(true,false,"completed","cancelled"),"cancelled build not ready");
    check(AutomaticUpdatePolicy.scanSummary(0,1,0,0,0).contains("recent file"),"recent copy visible");
    check(AutomaticUpdatePolicy.scanSummary(0,0,2,0,0).contains("2 old or incompatible"),"incompatible files visible");
    check(AutomaticUpdatePolicy.scanSummary(0,0,0,1,0).contains("previously blocked"),"blocked file visible");
    check(AutomaticUpdatePolicy.scanSummary(0,0,0,0,1).contains("invalid or incomplete"),"invalid file visible");
    check(AutomaticUpdatePolicy.scanSummary(0,1,2,3,4).contains("4 invalid"),"mixed scan visible");
    check(AutomaticUpdatePolicy.scanSummary(1,1,2,3,4).equals("Compatible update detected"),"compatible priority");
    check(AutomaticUpdatePolicy.scanSummary(2,1,2,3,4).equals("Multiple compatible updates"),"conflict priority");
    check(AutomaticUpdatePolicy.scanSummary(0,0,0,0,0).equals("No compatible new update found"),"empty folder");
    check(AutomaticUpdatePolicy.readableCandidate(-1,200,0,22000),"unknown size allowed through bounded parser");
    check(!AutomaticUpdatePolicy.readableCandidate(-1,200,20000,22000),"unknown recent file waits");
    check(!AutomaticUpdatePolicy.readableCandidate(-2,200,0,22000),"invalid negative size denied");
    check(!AutomaticUpdatePolicy.readableCandidate(201,200,0,22000),"oversize denied");
    check(AutomaticUpdatePolicy.submissionReason("Repository source differs from this update's expected base.").equals("Repository base mismatch"),"base mismatch diagnosis");
    check(AutomaticUpdatePolicy.submissionReason("GitHub build request HTTP 403. Check source-token permissions").contains("HTTP 403"),"denied source access diagnosis");
    check(AutomaticUpdatePolicy.submissionReason("credential fixture").equals("Submission not confirmed"),"private exception details omitted");
    // Update 78: this reason stands in a notice, so it follows the language of the app.
    Lang.set("de","en");for(String m:new String[]{"Repository source differs from this","Another source build is pending","GitHub build request HTTP 403","GitHub build request HTTP 429","credential fixture"}){String de=AutomaticUpdatePolicy.submissionReason(m);Lang.set("en","de");check(!de.equals(AutomaticUpdatePolicy.submissionReason(m))&&!de.contains("fixture"),"reason in German: "+de);Lang.set("de","en");}
    System.out.println(n+" automatic update policy checks passed");
  }
}
