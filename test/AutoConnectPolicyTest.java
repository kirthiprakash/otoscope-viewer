package local.otoscope.viewer;

public final class AutoConnectPolicyTest {
    static int checks;
    static void check(boolean ok,String name){checks++;if(!ok)throw new AssertionError(name);}
    public static void main(String[] args){
        AutoConnectPolicy p=new AutoConnectPolicy();
        check(!p.request(30000,-1),"no scan means no connection");
        check(!p.request(30000,9999),"reject stale scan");
        check(!p.request(30000,30001),"reject future timestamp");
        check(p.request(30000,29900),"request fresh specific camera");
        check(!p.request(30001,30000),"one pending request only");
        p.available(31000);check(!p.timedOut(37999),"startup grace");
        p.frame(37000);check(!p.timedOut(43999),"live frame extends session");
        check(p.timedOut(44000),"seven seconds without frame");
        p.released(44000);check(!p.request(60000,43000),"old beacon cannot reconnect after release");
        check(!p.request(58000,57000),"cooldown");
        check(p.request(60000,59900),"fresh sighting after cooldown reconnects");
        p.pause();check(!p.request(90000,89900),"manual disconnect or denial suppresses requests");
        p.resume();check(p.request(90000,89900),"explicit reconnect rearms");
        p.pause();p.available(91000);check(p.phase==AutoConnectPolicy.Phase.PAUSED,"late callback cannot reactivate paused session");
        p.resume();p.frame(92000);check(!p.timedOut(99000),"late frame cannot create a streaming session");
        System.out.println("PASS: "+checks+" automatic connection policy checks.");
    }
}
