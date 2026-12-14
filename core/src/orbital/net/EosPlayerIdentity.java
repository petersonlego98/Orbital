package orbital.net;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Stable server-side identity derived from the sender authenticated by EOS P2P. */
public final class EosPlayerIdentity{
    private EosPlayerIdentity(){
    }

    public static String uuid(String puid){
        return UUID.nameUUIDFromBytes(("orbital:eos:" + puid).getBytes(StandardCharsets.UTF_8)).toString();
    }
}
