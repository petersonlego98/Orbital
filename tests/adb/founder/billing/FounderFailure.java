package orbital.android;

import java.io.IOException;

enum FounderFailure{
    ACCOUNT_MISMATCH("Esta compra está vinculada a outra conta Google. Entre com a conta usada na compra."),
    COMMUNICATION_ERROR("Não foi possível consultar o servidor. Verifique a conexão e toque em Restaurar."),
    VERIFY_ERROR("Não foi possível validar a compra. Toque em Restaurar para repetir.");

    final String message;

    FounderFailure(String message){
        this.message = message;
    }

    static FounderFailure classify(Exception error){
        if(error instanceof FounderServer.Rejected){
            FounderServer.Rejected rejection = (FounderServer.Rejected)error;
            if(rejection.mismatch) return ACCOUNT_MISMATCH;
            int code = rejection.code;
            return code == 408 || code == 429 || code >= 500 ? COMMUNICATION_ERROR : VERIFY_ERROR;
        }
        return error instanceof IOException ? COMMUNICATION_ERROR : VERIFY_ERROR;
    }
}
