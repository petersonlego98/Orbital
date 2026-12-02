package orbital.net;

import arc.util.serialization.*;
import org.junit.jupiter.api.*;

import java.nio.charset.*;

import static org.junit.jupiter.api.Assertions.*;

class EosIdentityBridgeTest{
    @Test
    void jwtSubjectReadsTheSubClaim(){
        String payload = "{\"sub\":\"google-subject-123\",\"exp\":9999999999}";
        String encoded = new String(Base64Coder.encode(payload.getBytes(StandardCharsets.UTF_8)))
            .replace('+', '-').replace('/', '_').replace("=", "");

        // Header and signature are irrelevant: only the payload is decoded here. Verification
        // happens in the backends, not in the client.
        assertEquals("google-subject-123", EosIdentityBridge.jwtSubject("header." + encoded + ".sig"));
    }

    @Test
    void jwtSubjectReturnsNullForMalformedTokens(){
        assertNull(EosIdentityBridge.jwtSubject("not-a-jwt"));
        assertNull(EosIdentityBridge.jwtSubject("a.b"));
    }
}
