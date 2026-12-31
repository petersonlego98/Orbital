package orbital.android;

import java.nio.file.*;
import orbital.service.FounderAppearance;
import orbital.service.FounderInventory.Status;

/** Exercise the real client decoder with the local Edge Function responses. */
public final class FounderResponseTest{
    public static void main(String[] args) throws Exception{
        String yes = Files.readString(Path.of(args[0],"granted.json"));
        String no = Files.readString(Path.of(args[0],"revoked.json"));
        FounderAppearance appearance = new FounderAppearance();
        int id = appearance.reset();
        appearance.receive(id, FounderStatusClient.decode(yes, true));
        if(!appearance.active()) throw new AssertionError("grant");
        appearance.receive(id, FounderStatusClient.decode(no, true));
        if(appearance.active()) throw new AssertionError("revocation");
        if(FounderStatusClient.decode(yes,false) != Status.serverError) throw new AssertionError("missing token");
        for(String invalid : new String[]{"{}", "bad JSON", yes.replace("founder_pack","founder_test"),
            yes.replace("ENTITLED","PURCHASED"), yes.replace("false","true"),yes.replace("true","\"true\"")}){
            if(FounderStatusClient.decode(invalid,true) != Status.serverError) throw new AssertionError(invalid);
        }
        System.out.println("Founder response contract passed");
    }
}
