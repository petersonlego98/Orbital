package orbital.android;

import java.io.ByteArrayInputStream;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

public final class FounderFailureAndroid{
    private static void expect(Exception error, FounderFailure expected){
        if(FounderFailure.classify(error) != expected) throw new AssertionError(expected);
        System.out.println("PASS " + expected.name() + " " + expected.message);
    }

    private static FounderServer.Rejected response(int code, String body){
        return new FounderServer.Rejected(code, new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
    }

    public static void main(String[] args){
        String mismatch = "{\"code\":\"ACCOUNT_MISMATCH\"}";
        expect(response(409, mismatch), FounderFailure.ACCOUNT_MISMATCH);
        expect(response(409, "{}"), FounderFailure.VERIFY_ERROR);
        expect(response(409, "invalid"), FounderFailure.VERIFY_ERROR);
        expect(response(503, mismatch), FounderFailure.COMMUNICATION_ERROR);
        expect(new SocketTimeoutException(), FounderFailure.COMMUNICATION_ERROR);
    }
}
