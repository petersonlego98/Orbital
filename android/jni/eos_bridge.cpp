#include <jni.h>
#include <string>
#include <cstring>
#include <atomic>
#include <android/log.h>

#define ORBITAL_EOS_TAG "OrbitalEOS"

#ifdef ORBITAL_EOS_UNAVAILABLE
//No EOS SDK binary for this ABI: keep the JNI symbols present but inert so the app
//still installs and runs on 32-bit devices. EosBridge falls back to ArcNet.
extern "C" {
JNIEXPORT jboolean JNICALL Java_orbital_net_EosBridge_nativeInit(
    JNIEnv*, jclass, jstring, jstring, jstring, jstring, jstring, jstring) {
    __android_log_print(ANDROID_LOG_WARN, ORBITAL_EOS_TAG,
        "orbital_eos was built without the EOS SDK for this ABI; EOS is disabled");
    return JNI_FALSE;
}
JNIEXPORT void JNICALL Java_orbital_net_EosBridge_nativeTick(JNIEnv*, jclass) {}
JNIEXPORT void JNICALL Java_orbital_net_EosBridge_nativeShutdown(JNIEnv*, jclass) {}
JNIEXPORT jstring JNICALL Java_orbital_net_EosBridge_nativeConnectLogin(
    JNIEnv* env, jclass, jstring, jstring, jint) { return env->NewStringUTF(""); }
JNIEXPORT jstring JNICALL Java_orbital_net_EosBridge_nativeGetLocalPuid(
    JNIEnv* env, jclass) { return env->NewStringUTF(""); }
JNIEXPORT jboolean JNICALL Java_orbital_net_EosBridge_nativeSendPacket(
    JNIEnv*, jclass, jstring, jstring, jbyteArray, jint, jboolean) { return JNI_FALSE; }
JNIEXPORT jint JNICALL Java_orbital_net_EosBridge_nativeReceivePacket(
    JNIEnv*, jclass, jobjectArray, jbyteArray) { return 0; }
JNIEXPORT void JNICALL Java_orbital_net_EosBridge_nativeCloseConnection(
    JNIEnv*, jclass, jstring, jstring) {}
JNIEXPORT jboolean JNICALL Java_orbital_net_EosBridge_nativeCreateLobby(
    JNIEnv*, jclass, jint) { return JNI_FALSE; }
JNIEXPORT jboolean JNICALL Java_orbital_net_EosBridge_nativeCreateMobaLobby(JNIEnv*, jclass) { return JNI_FALSE; }
JNIEXPORT void JNICALL Java_orbital_net_EosBridge_nativeSetMobaPeers(JNIEnv*, jclass, jobjectArray) {}
JNIEXPORT jboolean JNICALL Java_orbital_net_EosBridge_nativeJoinLobby(
    JNIEnv*, jclass, jstring) { return JNI_FALSE; }
JNIEXPORT void JNICALL Java_orbital_net_EosBridge_nativeLeaveLobby(JNIEnv*, jclass) {}
JNIEXPORT jint JNICALL Java_orbital_net_EosBridge_nativeLobbyStatus(JNIEnv*, jclass) { return 0; }
JNIEXPORT jstring JNICALL Java_orbital_net_EosBridge_nativeLobbyId(JNIEnv* env, jclass) {
    return env->NewStringUTF("");
}
JNIEXPORT jstring JNICALL Java_orbital_net_EosBridge_nativeLobbyError(JNIEnv* env, jclass) {
    return env->NewStringUTF("");
}
JNIEXPORT jstring JNICALL Java_orbital_net_EosBridge_nativeLobbyOwner(JNIEnv* env, jclass) {
    return env->NewStringUTF("");
}
JNIEXPORT jobjectArray JNICALL Java_orbital_net_EosBridge_nativeLobbyMembers(JNIEnv* env, jclass) {
    return env->NewObjectArray(0, env->FindClass("java/lang/String"), nullptr);
}
JNIEXPORT jint JNICALL Java_orbital_net_EosBridge_nativeLobbyMaxMembers(JNIEnv*, jclass) { return 0; }
JNIEXPORT jint JNICALL Java_orbital_net_EosBridge_nativeConnectLoginStatus(JNIEnv*, jclass) { return 0; }
JNIEXPORT jstring JNICALL Java_orbital_net_EosBridge_nativeConnectLoginError(JNIEnv* env, jclass) {
    return env->NewStringUTF("");
}
JNIEXPORT jint JNICALL Java_orbital_net_EosBridge_nativePollClosedPeer(JNIEnv*, jclass, jobjectArray) { return -1; }
JNIEXPORT jboolean JNICALL Java_orbital_net_EosBridge_nativeConsumeReloginRequest(JNIEnv*, jclass) { return JNI_FALSE; }
JNIEXPORT void JNICALL Java_orbital_net_EosBridge_nativeSetHosting(JNIEnv*, jclass, jboolean) {}
JNIEXPORT void JNICALL Java_orbital_net_EosBridge_nativeSetRemoteHost(JNIEnv*, jclass, jstring) {}
JNIEXPORT void JNICALL Java_orbital_net_EosBridge_nativeSetAllowedPeers(JNIEnv*, jclass, jobjectArray) {}
JNIEXPORT jboolean JNICALL Java_orbital_net_EosBridge_nativeSetApplicationStatus(JNIEnv*, jclass, jint) { return JNI_FALSE; }
JNIEXPORT jboolean JNICALL Java_orbital_net_EosBridge_nativeSetNetworkStatus(JNIEnv*, jclass, jint) { return JNI_FALSE; }
}
#else

//The SDK headers only exist when the proprietary SDK has been provisioned; the
//#ifdef branch above is compiled when it has not, so these includes stay here.
#include "eos_sdk.h"
#include "eos_init.h"
#include "eos_connect.h"
#include "eos_p2p.h"
#include "eos_lobby.h"
#include "eos_logging.h"
#include <deque>
#include <random>
#include <unordered_set>

namespace {
    EOS_HPlatform g_platform = nullptr;
    EOS_HP2P g_p2p = nullptr;
    EOS_HConnect g_connect = nullptr;
    EOS_HLobby g_lobby = nullptr;
    EOS_ProductUserId g_localPuid = nullptr;
    EOS_NotificationId g_connRequestNotif = EOS_INVALID_NOTIFICATIONID;
    EOS_NotificationId g_connClosedNotif = EOS_INVALID_NOTIFICATIONID;
    EOS_NotificationId g_connInterruptedNotif = EOS_INVALID_NOTIFICATIONID;
    EOS_NotificationId g_authExpirationNotif = EOS_INVALID_NOTIFICATIONID;
    EOS_NotificationId g_loginStatusNotif = EOS_INVALID_NOTIFICATIONID;

    //Socket names must match EosNetProvider.SOCKET_NAME, FriendsChat.socketName and VoiceChat.socketName.
    const char* const kGameSocket = "OrbitalP2P";
    const char* const kChatSocket = "orbital-chat";
    const char* const kVoiceSocket = "orbital-voice";

    //Incoming connection policy, set from Java. The game socket is accepted while hosting or
    //from the host this client is joining; chat/voice only from peers Java allow-listed.
    bool g_hosting = false;
    std::string g_remoteHost;
    std::unordered_set<std::string> g_allowedPeers;
    std::unordered_set<std::string> g_mobaPeers;

    //Closed/interrupted P2P connections waiting for Java (nativePollClosedPeer).
    constexpr int kPeerEventInterrupted = 100;
    constexpr size_t kMaxPeerEvents = 256;
    struct PeerEvent { std::string puid; std::string socket; int reason; };
    std::deque<PeerEvent> g_peerEvents;

    //Set when the Connect session expires or is lost; Java must log in again with a fresh token.
    std::atomic<bool> g_reloginRequested{false};

    //0 idle, 1 pending, 2 logged in, 3 failed
    std::atomic<int> g_loginStatus{0};
    std::string g_loginError;

    //0 idle, 1 pending, 2 ready, 3 failed
    std::atomic<int> g_lobbyStatus{0};
    std::string g_lobbyId;
    std::string g_lobbyError;

    std::string jstrToStd(JNIEnv* env, jstring s) {
        if (!s) return "";
        const char* chars = env->GetStringUTFChars(s, nullptr);
        std::string out(chars ? chars : "");
        if (chars) env->ReleaseStringUTFChars(s, chars);
        return out;
    }

    std::string puidToStr(EOS_ProductUserId puid) {
        if (!EOS_ProductUserId_IsValid(puid)) return "";
        char buf[EOS_PRODUCTUSERID_MAX_LENGTH + 1] = {0};
        int32_t len = sizeof(buf);
        if (EOS_ProductUserId_ToString(puid, buf, &len) == EOS_EResult::EOS_Success) {
            return std::string(buf);
        }
        return "";
    }

    void setLobbyResult(bool ok, const char* lobbyId, EOS_EResult result) {
        if (ok && lobbyId && *lobbyId) {
            g_lobbyId = lobbyId;
            g_lobbyError.clear();
            g_lobbyStatus.store(2);
        } else {
            g_lobbyId.clear();
            g_lobbyError = EOS_EResult_ToString(result);
            g_lobbyStatus.store(3);
        }
    }

    void EOS_CALL onEosLog(const EOS_LogMessage* msg) {
        if (!msg) return;
        int prio = ANDROID_LOG_INFO;
        if (msg->Level <= EOS_ELogLevel::EOS_LOG_Error) prio = ANDROID_LOG_ERROR;
        else if (msg->Level <= EOS_ELogLevel::EOS_LOG_Warning) prio = ANDROID_LOG_WARN;
        __android_log_print(prio, ORBITAL_EOS_TAG, "[%s] %s",
            msg->Category ? msg->Category : "?", msg->Message ? msg->Message : "");
    }

    void logResult(const char* what, EOS_EResult result) {
        if (result != EOS_EResult::EOS_Success) {
            __android_log_print(ANDROID_LOG_WARN, ORBITAL_EOS_TAG, "%s: %s", what, EOS_EResult_ToString(result));
        }
    }

    bool shouldAccept(const std::string& remote, const char* socket) {
        if (remote.empty()) return false;
        if (std::strcmp(socket, "OrbitalMoba") == 0) return g_mobaPeers.count(remote) > 0;
        if (std::strcmp(socket, kGameSocket) == 0) {
            return g_hosting || (!g_remoteHost.empty() && remote == g_remoteHost);
        }
        if (std::strcmp(socket, kChatSocket) == 0 || std::strcmp(socket, kVoiceSocket) == 0) {
            return g_allowedPeers.count(remote) > 0;
        }
        return false;
    }

    void EOS_CALL onIncomingConnectionRequest(const EOS_P2P_OnIncomingConnectionRequestInfo* info) {
        if (!g_p2p || !info || !info->SocketId) return;
        std::string remote = puidToStr(info->RemoteUserId);
        if (!shouldAccept(remote, info->SocketId->SocketName)) {
            //not accepting leaves the request pending until the SDK times it out
            __android_log_print(ANDROID_LOG_INFO, ORBITAL_EOS_TAG, "Ignored P2P request from %s on %s",
                remote.c_str(), info->SocketId->SocketName);
            return;
        }
        EOS_P2P_AcceptConnectionOptions opts = {};
        opts.ApiVersion = EOS_P2P_ACCEPTCONNECTION_API_LATEST;
        opts.LocalUserId = g_localPuid;
        opts.RemoteUserId = info->RemoteUserId;
        opts.SocketId = info->SocketId;
        logResult("EOS_P2P_AcceptConnection", EOS_P2P_AcceptConnection(g_p2p, &opts));
    }

    void pushPeerEvent(EOS_ProductUserId remote, const EOS_P2P_SocketId* socket, int reason) {
        if (g_peerEvents.size() >= kMaxPeerEvents) g_peerEvents.pop_front();
        g_peerEvents.push_back({puidToStr(remote), socket ? std::string(socket->SocketName) : std::string(), reason});
    }

    void EOS_CALL onPeerConnectionClosed(const EOS_P2P_OnRemoteConnectionClosedInfo* info) {
        if (!info) return;
        pushPeerEvent(info->RemoteUserId, info->SocketId, static_cast<int>(info->Reason));
    }

    void EOS_CALL onPeerConnectionInterrupted(const EOS_P2P_OnPeerConnectionInterruptedInfo* info) {
        if (!info) return;
        pushPeerEvent(info->RemoteUserId, info->SocketId, kPeerEventInterrupted);
    }

    void EOS_CALL onAuthExpiration(const EOS_Connect_AuthExpirationCallbackInfo*) {
        __android_log_print(ANDROID_LOG_INFO, ORBITAL_EOS_TAG, "EOS Connect auth is about to expire");
        g_reloginRequested.store(true);
    }

    void EOS_CALL onLoginStatusChanged(const EOS_Connect_LoginStatusChangedCallbackInfo* info) {
        if (!info || info->CurrentStatus != EOS_ELoginStatus::EOS_LS_NotLoggedIn) return;
        __android_log_print(ANDROID_LOG_WARN, ORBITAL_EOS_TAG, "EOS Connect session lost");
        g_localPuid = nullptr;
        g_loginStatus.store(0);
        g_reloginRequested.store(true);
    }

    //Notifications that need a logged-in local user. Idempotent; called once a PUID exists.
    void registerUserNotifies() {
        if (!g_p2p || !EOS_ProductUserId_IsValid(g_localPuid)) return;
        //SocketId NULL: one listener for every socket; shouldAccept() filters by name.
        if (g_connRequestNotif == EOS_INVALID_NOTIFICATIONID) {
            EOS_P2P_AddNotifyPeerConnectionRequestOptions reqOpts = {};
            reqOpts.ApiVersion = EOS_P2P_ADDNOTIFYPEERCONNECTIONREQUEST_API_LATEST;
            reqOpts.LocalUserId = g_localPuid;
            reqOpts.SocketId = nullptr;
            g_connRequestNotif = EOS_P2P_AddNotifyPeerConnectionRequest(g_p2p, &reqOpts, nullptr, onIncomingConnectionRequest);
        }
        if (g_connClosedNotif == EOS_INVALID_NOTIFICATIONID) {
            EOS_P2P_AddNotifyPeerConnectionClosedOptions closedOpts = {};
            closedOpts.ApiVersion = EOS_P2P_ADDNOTIFYPEERCONNECTIONCLOSED_API_LATEST;
            closedOpts.LocalUserId = g_localPuid;
            closedOpts.SocketId = nullptr;
            g_connClosedNotif = EOS_P2P_AddNotifyPeerConnectionClosed(g_p2p, &closedOpts, nullptr, onPeerConnectionClosed);
        }
        if (g_connInterruptedNotif == EOS_INVALID_NOTIFICATIONID) {
            EOS_P2P_AddNotifyPeerConnectionInterruptedOptions intOpts = {};
            intOpts.ApiVersion = EOS_P2P_ADDNOTIFYPEERCONNECTIONINTERRUPTED_API_LATEST;
            intOpts.LocalUserId = g_localPuid;
            intOpts.SocketId = nullptr;
            g_connInterruptedNotif = EOS_P2P_AddNotifyPeerConnectionInterrupted(g_p2p, &intOpts, nullptr, onPeerConnectionInterrupted);
        }
    }

    void setLoggedIn(EOS_ProductUserId puid) {
        g_localPuid = puid;
        g_loginError.clear();
        g_loginStatus.store(2);
        registerUserNotifies();
    }

    void setLoginFailed(const char* what, EOS_EResult result) {
        logResult(what, result);
        g_loginError = EOS_EResult_ToString(result);
        g_loginStatus.store(3);
    }

    void EOS_CALL onCreateUserComplete(const EOS_Connect_CreateUserCallbackInfo* info) {
        if (!info) return;
        if (info->ResultCode == EOS_EResult::EOS_Success) {
            setLoggedIn(info->LocalUserId);
        } else {
            setLoginFailed("EOS_Connect_CreateUser", info->ResultCode);
        }
    }

    void EOS_CALL onConnectLoginComplete(const EOS_Connect_LoginCallbackInfo* info) {
        if (!info) return;
        if (info->ResultCode == EOS_EResult::EOS_Success) {
            setLoggedIn(info->LocalUserId);
        } else if (info->ResultCode == EOS_EResult::EOS_InvalidUser && info->ContinuanceToken && g_connect) {
            //first login of this external account in the product: create its Product User
            EOS_Connect_CreateUserOptions createOpts = {};
            createOpts.ApiVersion = EOS_CONNECT_CREATEUSER_API_LATEST;
            createOpts.ContinuanceToken = info->ContinuanceToken;
            EOS_Connect_CreateUser(g_connect, &createOpts, nullptr, onCreateUserComplete);
        } else {
            setLoginFailed("EOS_Connect_Login", info->ResultCode);
        }
    }

    // The lobby ID is what players type to join, so it is a short code instead of the 32
    // characters the backend would assign. No 0/O/1/I/L: they are misread on a phone.
    const char kLobbyCodeAlphabet[] = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    const int kLobbyCodeLength = 6;
    uint32_t g_createMaxPlayers = 0;
    bool g_createMoba = false;
    int g_createRetries = 0;

    std::string newLobbyCode() {
        static std::mt19937 rng{std::random_device{}()};
        std::uniform_int_distribution<size_t> pick(0, sizeof(kLobbyCodeAlphabet) - 2);
        std::string code;
        for (int i = 0; i < kLobbyCodeLength; i++) code += kLobbyCodeAlphabet[pick(rng)];
        return code;
    }

    void EOS_CALL onCreateLobby(const EOS_Lobby_CreateLobbyCallbackInfo* info);

    void requestCreateLobby() {
        std::string code = newLobbyCode();
        EOS_Lobby_CreateLobbyOptions opts = {};
        opts.ApiVersion = EOS_LOBBY_CREATELOBBY_API_LATEST;
        opts.LocalUserId = g_localPuid;
        opts.MaxLobbyMembers = g_createMaxPlayers;
        opts.PermissionLevel = EOS_ELobbyPermissionLevel::EOS_LPL_PUBLICADVERTISED;
        opts.bPresenceEnabled = EOS_FALSE;
        opts.bAllowInvites = EOS_TRUE;
        opts.BucketId = g_createMoba ? "orbital-moba" : "orbital";
        opts.bDisableHostMigration = g_createMoba ? EOS_FALSE : EOS_TRUE;
        opts.bEnableRTCRoom = EOS_FALSE;
        opts.bEnableJoinById = EOS_TRUE;
        opts.LobbyId = code.c_str();
        EOS_Lobby_CreateLobby(g_lobby, &opts, nullptr, onCreateLobby);
    }

    void EOS_CALL onCreateLobby(const EOS_Lobby_CreateLobbyCallbackInfo* info) {
        if (!info) return;
        // The code is random, so another live lobby may already hold it: draw again.
        if (info->ResultCode == EOS_EResult::EOS_Lobby_LobbyAlreadyExists && g_createRetries-- > 0
            && g_lobby && EOS_ProductUserId_IsValid(g_localPuid)) {
            requestCreateLobby();
            return;
        }
        setLobbyResult(info->ResultCode == EOS_EResult::EOS_Success, info->LobbyId, info->ResultCode);
    }

    void EOS_CALL onJoinLobbyById(const EOS_Lobby_JoinLobbyByIdCallbackInfo* info) {
        if (!info) return;
        setLobbyResult(info->ResultCode == EOS_EResult::EOS_Success, info->LobbyId, info->ResultCode);
    }

    void EOS_CALL onLeaveLobby(const EOS_Lobby_LeaveLobbyCallbackInfo* info) {
        if (!info) return;
        // A leave still in flight when create/join started belongs to the old lobby: it must not
        // wipe the state of the new one.
        if (!info->LobbyId || g_lobbyId != info->LobbyId) return;
        if (info->ResultCode == EOS_EResult::EOS_Success) {
            g_lobbyId.clear();
            g_lobbyError.clear();
            g_lobbyStatus.store(0);
        } else {
            g_lobbyError = EOS_EResult_ToString(info->ResultCode);
            g_lobbyStatus.store(3);
        }
    }

    // Leaves the current lobby, if any, before a create/join replaces it; otherwise the old
    // membership keeps a slot until EOS times it out. The callback is ignored by onLeaveLobby
    // because g_lobbyId no longer matches.
    void leaveCurrentLobby() {
        if (!g_lobby || g_lobbyId.empty() || !EOS_ProductUserId_IsValid(g_localPuid)) return;
        EOS_Lobby_LeaveLobbyOptions opts = {};
        opts.ApiVersion = EOS_LOBBY_LEAVELOBBY_API_LATEST;
        opts.LocalUserId = g_localPuid;
        opts.LobbyId = g_lobbyId.c_str();
        EOS_Lobby_LeaveLobby(g_lobby, &opts, nullptr, onLeaveLobby);
    }

    EOS_HLobbyDetails copyLobbyDetails() {
        if (!g_lobby || g_lobbyId.empty() || !EOS_ProductUserId_IsValid(g_localPuid)) return nullptr;
        EOS_Lobby_CopyLobbyDetailsHandleOptions opts = {};
        opts.ApiVersion = EOS_LOBBY_COPYLOBBYDETAILSHANDLE_API_LATEST;
        opts.LobbyId = g_lobbyId.c_str();
        opts.LocalUserId = g_localPuid;
        EOS_HLobbyDetails details = nullptr;
        if (EOS_Lobby_CopyLobbyDetailsHandle(g_lobby, &opts, &details) != EOS_EResult::EOS_Success) {
            return nullptr;
        }
        return details;
    }
}

extern "C" {

JNIEXPORT jboolean JNICALL
Java_orbital_net_EosBridge_nativeInit(
    JNIEnv* env, jclass,
    jstring jProductId, jstring jSandboxId, jstring jDeploymentId,
    jstring jClientId, jstring jClientSecret, jstring jProductName
) {
    if (g_platform) return JNI_TRUE;

    std::string productName = jstrToStd(env, jProductName);
    std::string productId = jstrToStd(env, jProductId);
    std::string sandboxId = jstrToStd(env, jSandboxId);
    std::string deploymentId = jstrToStd(env, jDeploymentId);
    std::string clientId = jstrToStd(env, jClientId);
    std::string clientSecret = jstrToStd(env, jClientSecret);

    EOS_InitializeOptions initOpts = {};
    initOpts.ApiVersion = EOS_INITIALIZE_API_LATEST;
    initOpts.ProductName = productName.c_str();
    initOpts.ProductVersion = "1.0";
    EOS_EResult initResult = EOS_Initialize(&initOpts);
    if (initResult != EOS_EResult::EOS_Success) {
        logResult("EOS_Initialize", initResult);
        return JNI_FALSE;
    }
    //only valid after EOS_Initialize; the default level already reports warnings and errors
    logResult("EOS_Logging_SetCallback", EOS_Logging_SetCallback(onEosLog));

    EOS_Platform_Options platOpts = {};
    platOpts.ApiVersion = EOS_PLATFORM_OPTIONS_API_LATEST;
    platOpts.ProductId = productId.c_str();
    platOpts.SandboxId = sandboxId.c_str();
    platOpts.DeploymentId = deploymentId.c_str();
    platOpts.ClientCredentials.ClientId = clientId.c_str();
    platOpts.ClientCredentials.ClientSecret = clientSecret.c_str();
    platOpts.Flags = EOS_PF_DISABLE_OVERLAY;

    g_platform = EOS_Platform_Create(&platOpts);
    if (!g_platform) {
        __android_log_print(ANDROID_LOG_ERROR, ORBITAL_EOS_TAG,
            "EOS_Platform_Create failed: check the product/sandbox/deployment/client IDs");
        //EOS_Initialize already succeeded: undo it or every later init would fail
        //with EOS_AlreadyInitialized and EOS would stay unavailable for this session.
        EOS_Shutdown();
        return JNI_FALSE;
    }

    g_connect = EOS_Platform_GetConnectInterface(g_platform);
    g_p2p = EOS_Platform_GetP2PInterface(g_platform);
    g_lobby = EOS_Platform_GetLobbyInterface(g_platform);

    if (g_p2p) {
        EOS_P2P_SetRelayControlOptions relayOpts = {};
        relayOpts.ApiVersion = EOS_P2P_SETRELAYCONTROL_API_LATEST;
        relayOpts.RelayControl = EOS_ERelayControl::EOS_RC_AllowRelays;
        logResult("EOS_P2P_SetRelayControl", EOS_P2P_SetRelayControl(g_p2p, &relayOpts));
    }

    //Connect-level notifications do not depend on a logged-in user.
    if (g_connect) {
        EOS_Connect_AddNotifyAuthExpirationOptions expOpts = {};
        expOpts.ApiVersion = EOS_CONNECT_ADDNOTIFYAUTHEXPIRATION_API_LATEST;
        g_authExpirationNotif = EOS_Connect_AddNotifyAuthExpiration(g_connect, &expOpts, nullptr, onAuthExpiration);

        EOS_Connect_AddNotifyLoginStatusChangedOptions statusOpts = {};
        statusOpts.ApiVersion = EOS_CONNECT_ADDNOTIFYLOGINSTATUSCHANGED_API_LATEST;
        g_loginStatusNotif = EOS_Connect_AddNotifyLoginStatusChanged(g_connect, &statusOpts, nullptr, onLoginStatusChanged);
    }

    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_orbital_net_EosBridge_nativeTick(JNIEnv*, jclass) {
    if (g_platform) {
        EOS_Platform_Tick(g_platform);
    }
}

JNIEXPORT void JNICALL
Java_orbital_net_EosBridge_nativeShutdown(JNIEnv*, jclass) {
    if (g_p2p && g_connRequestNotif != EOS_INVALID_NOTIFICATIONID) {
        EOS_P2P_RemoveNotifyPeerConnectionRequest(g_p2p, g_connRequestNotif);
    }
    if (g_p2p && g_connClosedNotif != EOS_INVALID_NOTIFICATIONID) {
        EOS_P2P_RemoveNotifyPeerConnectionClosed(g_p2p, g_connClosedNotif);
    }
    if (g_p2p && g_connInterruptedNotif != EOS_INVALID_NOTIFICATIONID) {
        EOS_P2P_RemoveNotifyPeerConnectionInterrupted(g_p2p, g_connInterruptedNotif);
    }
    if (g_connect && g_authExpirationNotif != EOS_INVALID_NOTIFICATIONID) {
        EOS_Connect_RemoveNotifyAuthExpiration(g_connect, g_authExpirationNotif);
    }
    if (g_connect && g_loginStatusNotif != EOS_INVALID_NOTIFICATIONID) {
        EOS_Connect_RemoveNotifyLoginStatusChanged(g_connect, g_loginStatusNotif);
    }
    g_connRequestNotif = EOS_INVALID_NOTIFICATIONID;
    g_connClosedNotif = EOS_INVALID_NOTIFICATIONID;
    g_connInterruptedNotif = EOS_INVALID_NOTIFICATIONID;
    g_authExpirationNotif = EOS_INVALID_NOTIFICATIONID;
    g_loginStatusNotif = EOS_INVALID_NOTIFICATIONID;
    if (g_platform) {
        EOS_Platform_Release(g_platform);
        g_platform = nullptr;
    }
    EOS_Shutdown();
    g_p2p = nullptr;
    g_connect = nullptr;
    g_lobby = nullptr;
    g_localPuid = nullptr;
    g_lobbyStatus.store(0);
    g_mobaPeers.clear();
    g_lobbyId.clear();
    g_lobbyError.clear();
    g_loginStatus.store(0);
    g_loginError.clear();
    g_reloginRequested.store(false);
    g_peerEvents.clear();
    //the accept policy (hosting/remote host/allowed peers) is owned by Java and kept
}

JNIEXPORT jstring JNICALL
Java_orbital_net_EosBridge_nativeConnectLogin(
    JNIEnv* env, jclass,
    jstring jDisplayName, jstring jExternalToken, jint credentialType
) {
    if (!g_connect) return env->NewStringUTF("");

    std::string displayName = jstrToStd(env, jDisplayName);
    std::string token = jstrToStd(env, jExternalToken);

    EOS_Connect_Credentials creds = {};
    creds.ApiVersion = EOS_CONNECT_CREDENTIALS_API_LATEST;
    creds.Token = token.c_str();
    creds.Type = static_cast<EOS_EExternalCredentialType>(credentialType);

    EOS_Connect_UserLoginInfo userInfo = {};
    userInfo.ApiVersion = EOS_CONNECT_USERLOGININFO_API_LATEST;
    userInfo.DisplayName = displayName.c_str();

    EOS_Connect_LoginOptions loginOpts = {};
    loginOpts.ApiVersion = EOS_CONNECT_LOGIN_API_LATEST;
    loginOpts.Credentials = &creds;
    loginOpts.UserLoginInfo = &userInfo;

    g_loginStatus.store(1);
    g_loginError.clear();
    g_reloginRequested.store(false);
    EOS_Connect_Login(g_connect, &loginOpts, nullptr, onConnectLoginComplete);
    return env->NewStringUTF(puidToStr(g_localPuid).c_str());
}

JNIEXPORT jstring JNICALL
Java_orbital_net_EosBridge_nativeGetLocalPuid(JNIEnv* env, jclass) {
    if (!g_platform) return env->NewStringUTF("");
    std::string puid = puidToStr(g_localPuid);
    if (!puid.empty()) registerUserNotifies();
    return env->NewStringUTF(puid.c_str());
}

JNIEXPORT jint JNICALL
Java_orbital_net_EosBridge_nativeConnectLoginStatus(JNIEnv*, jclass) {
    return g_loginStatus.load();
}

JNIEXPORT jstring JNICALL
Java_orbital_net_EosBridge_nativeConnectLoginError(JNIEnv* env, jclass) {
    return env->NewStringUTF(g_loginError.c_str());
}

JNIEXPORT jint JNICALL
Java_orbital_net_EosBridge_nativePollClosedPeer(JNIEnv* env, jclass, jobjectArray out) {
    if (g_peerEvents.empty() || !out || env->GetArrayLength(out) < 2) return -1;
    PeerEvent ev = g_peerEvents.front();
    g_peerEvents.pop_front();
    env->SetObjectArrayElement(out, 0, env->NewStringUTF(ev.puid.c_str()));
    env->SetObjectArrayElement(out, 1, env->NewStringUTF(ev.socket.c_str()));
    return static_cast<jint>(ev.reason);
}

JNIEXPORT jboolean JNICALL
Java_orbital_net_EosBridge_nativeConsumeReloginRequest(JNIEnv*, jclass) {
    return g_reloginRequested.exchange(false) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_orbital_net_EosBridge_nativeSetHosting(JNIEnv*, jclass, jboolean hosting) {
    g_hosting = hosting == JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_orbital_net_EosBridge_nativeSetRemoteHost(JNIEnv* env, jclass, jstring jPuid) {
    g_remoteHost = jstrToStd(env, jPuid);
}

static void replacePeers(JNIEnv* env, jobjectArray jPuids, std::unordered_set<std::string>& peers) {
    peers.clear();
    if (!jPuids) return;
    jsize count = env->GetArrayLength(jPuids);
    for (jsize i = 0; i < count; ++i) {
        jstring s = static_cast<jstring>(env->GetObjectArrayElement(jPuids, i));
        std::string puid = jstrToStd(env, s);
        if (s) env->DeleteLocalRef(s);
        if (!puid.empty()) peers.insert(puid);
    }
}

JNIEXPORT void JNICALL
Java_orbital_net_EosBridge_nativeSetAllowedPeers(JNIEnv* env, jclass, jobjectArray jPuids) {
    replacePeers(env, jPuids, g_allowedPeers);
}

JNIEXPORT void JNICALL
Java_orbital_net_EosBridge_nativeSetMobaPeers(JNIEnv* env, jclass, jobjectArray jPuids) {
    replacePeers(env, jPuids, g_mobaPeers);
}

JNIEXPORT jboolean JNICALL
Java_orbital_net_EosBridge_nativeSetApplicationStatus(JNIEnv*, jclass, jint status) {
    if (!g_platform || status < 0 || status > static_cast<jint>(EOS_EApplicationStatus::EOS_AS_Foreground)) return JNI_FALSE;
    EOS_EResult res = EOS_Platform_SetApplicationStatus(g_platform, static_cast<EOS_EApplicationStatus>(status));
    logResult("EOS_Platform_SetApplicationStatus", res);
    return res == EOS_EResult::EOS_Success ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_orbital_net_EosBridge_nativeSetNetworkStatus(JNIEnv*, jclass, jint status) {
    if (!g_platform || status < 0 || status > static_cast<jint>(EOS_ENetworkStatus::EOS_NS_Online)) return JNI_FALSE;
    EOS_EResult res = EOS_Platform_SetNetworkStatus(g_platform, static_cast<EOS_ENetworkStatus>(status));
    logResult("EOS_Platform_SetNetworkStatus", res);
    return res == EOS_EResult::EOS_Success ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_orbital_net_EosBridge_nativeSendPacket(
    JNIEnv* env, jclass,
    jstring jRemotePuid, jstring jSocketName,
    jbyteArray jData, jint length, jboolean reliable
) {
    if (!g_p2p || !EOS_ProductUserId_IsValid(g_localPuid)) return JNI_FALSE;
    if (!jData || length < 0 || length > env->GetArrayLength(jData)) return JNI_FALSE;

    std::string remoteStr = jstrToStd(env, jRemotePuid);
    std::string sockStr = jstrToStd(env, jSocketName);
    EOS_ProductUserId remotePuid = EOS_ProductUserId_FromString(remoteStr.c_str());
    if (!EOS_ProductUserId_IsValid(remotePuid)) return JNI_FALSE;

    EOS_P2P_SocketId socketId = {};
    socketId.ApiVersion = EOS_P2P_SOCKETID_API_LATEST;
    std::strncpy(socketId.SocketName, sockStr.c_str(), sizeof(socketId.SocketName) - 1);

    jbyte* bytes = env->GetByteArrayElements(jData, nullptr);
    EOS_P2P_SendPacketOptions sendOpts = {};
    sendOpts.ApiVersion = EOS_P2P_SENDPACKET_API_LATEST;
    sendOpts.LocalUserId = g_localPuid;
    sendOpts.RemoteUserId = remotePuid;
    sendOpts.SocketId = &socketId;
    sendOpts.Channel = 0;
    sendOpts.DataLengthBytes = static_cast<uint32_t>(length);
    sendOpts.Data = bytes;
    sendOpts.bAllowDelayedDelivery = EOS_TRUE;
    sendOpts.Reliability = reliable ? EOS_EPacketReliability::EOS_PR_ReliableOrdered
                                    : EOS_EPacketReliability::EOS_PR_UnreliableUnordered;

    EOS_EResult res = EOS_P2P_SendPacket(g_p2p, &sendOpts);
    env->ReleaseByteArrayElements(jData, bytes, JNI_ABORT);
    return res == EOS_EResult::EOS_Success ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_orbital_net_EosBridge_nativeReceivePacket(
    JNIEnv* env, jclass,
    jobjectArray outRemotePuid, jbyteArray outBuffer
) {
    if (!g_p2p || !EOS_ProductUserId_IsValid(g_localPuid)) return 0;

    EOS_P2P_ReceivePacketOptions recvOpts = {};
    recvOpts.ApiVersion = EOS_P2P_RECEIVEPACKET_API_LATEST;
    recvOpts.LocalUserId = g_localPuid;
    recvOpts.MaxDataSizeBytes = static_cast<uint32_t>(env->GetArrayLength(outBuffer));

    EOS_ProductUserId peer = nullptr;
    EOS_P2P_SocketId socketId = {};
    uint8_t channel = 0;
    uint32_t bytesWritten = 0;

    jbyte* buf = env->GetByteArrayElements(outBuffer, nullptr);
    EOS_EResult res = EOS_P2P_ReceivePacket(g_p2p, &recvOpts, &peer, &socketId, &channel, buf, &bytesWritten);
    env->ReleaseByteArrayElements(outBuffer, buf, 0);

    if (res != EOS_EResult::EOS_Success) return 0;

    std::string peerStr = puidToStr(peer);
    env->SetObjectArrayElement(outRemotePuid, 0, env->NewStringUTF(peerStr.c_str()));
    return static_cast<jint>(bytesWritten);
}

JNIEXPORT void JNICALL
Java_orbital_net_EosBridge_nativeCloseConnection(
    JNIEnv* env, jclass,
    jstring jRemotePuid, jstring jSocketName
) {
    if (!g_p2p || !EOS_ProductUserId_IsValid(g_localPuid)) return;

    std::string remoteStr = jstrToStd(env, jRemotePuid);
    std::string sockStr = jstrToStd(env, jSocketName);
    EOS_ProductUserId remotePuid = EOS_ProductUserId_FromString(remoteStr.c_str());
    if (!EOS_ProductUserId_IsValid(remotePuid)) return;

    EOS_P2P_SocketId socketId = {};
    socketId.ApiVersion = EOS_P2P_SOCKETID_API_LATEST;
    std::strncpy(socketId.SocketName, sockStr.c_str(), sizeof(socketId.SocketName) - 1);

    EOS_P2P_CloseConnectionOptions closeOpts = {};
    closeOpts.ApiVersion = EOS_P2P_CLOSECONNECTION_API_LATEST;
    closeOpts.LocalUserId = g_localPuid;
    closeOpts.RemoteUserId = remotePuid;
    closeOpts.SocketId = &socketId;
    EOS_P2P_CloseConnection(g_p2p, &closeOpts);
}

static jboolean startLobbyCreation(jint jMaxPlayers, bool moba) {
    if (!g_lobby || !EOS_ProductUserId_IsValid(g_localPuid)) return JNI_FALSE;

    uint32_t maxPlayers = static_cast<uint32_t>(jMaxPlayers);
    if (maxPlayers < 2) maxPlayers = 2;
    if (maxPlayers > 64) maxPlayers = 64;

    leaveCurrentLobby();
    g_lobbyStatus.store(1);
    g_lobbyId.clear();
    g_lobbyError.clear();

    g_createMaxPlayers = maxPlayers;
    g_createMoba = moba;
    g_createRetries = 3;
    requestCreateLobby();
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_orbital_net_EosBridge_nativeCreateLobby(JNIEnv*, jclass, jint jMaxPlayers) {
    return startLobbyCreation(jMaxPlayers, false);
}

JNIEXPORT jboolean JNICALL
Java_orbital_net_EosBridge_nativeCreateMobaLobby(JNIEnv*, jclass) {
    return startLobbyCreation(10, true);
}

JNIEXPORT jboolean JNICALL
Java_orbital_net_EosBridge_nativeJoinLobby(JNIEnv* env, jclass, jstring jLobbyId) {
    if (!g_lobby || !EOS_ProductUserId_IsValid(g_localPuid)) return JNI_FALSE;

    std::string lobbyId = jstrToStd(env, jLobbyId);
    if (lobbyId.empty() || lobbyId.size() >= EOS_LOBBY_MAX_LOBBYIDOVERRIDE_LENGTH) return JNI_FALSE;

    if (lobbyId != g_lobbyId) leaveCurrentLobby();
    g_lobbyStatus.store(1);
    g_lobbyId.clear();
    g_lobbyError.clear();

    EOS_Lobby_JoinLobbyByIdOptions opts = {};
    opts.ApiVersion = EOS_LOBBY_JOINLOBBYBYID_API_LATEST;
    opts.LobbyId = lobbyId.c_str();
    opts.LocalUserId = g_localPuid;
    opts.bPresenceEnabled = EOS_FALSE;

    EOS_Lobby_JoinLobbyById(g_lobby, &opts, nullptr, onJoinLobbyById);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_orbital_net_EosBridge_nativeLeaveLobby(JNIEnv*, jclass) {
    if (!g_lobby || g_lobbyId.empty() || !EOS_ProductUserId_IsValid(g_localPuid)) return;

    EOS_Lobby_LeaveLobbyOptions opts = {};
    opts.ApiVersion = EOS_LOBBY_LEAVELOBBY_API_LATEST;
    opts.LocalUserId = g_localPuid;
    opts.LobbyId = g_lobbyId.c_str();
    EOS_Lobby_LeaveLobby(g_lobby, &opts, nullptr, onLeaveLobby);
}

JNIEXPORT jint JNICALL
Java_orbital_net_EosBridge_nativeLobbyStatus(JNIEnv*, jclass) {
    return g_lobbyStatus.load();
}

JNIEXPORT jstring JNICALL
Java_orbital_net_EosBridge_nativeLobbyId(JNIEnv* env, jclass) {
    return env->NewStringUTF(g_lobbyId.c_str());
}

JNIEXPORT jstring JNICALL
Java_orbital_net_EosBridge_nativeLobbyError(JNIEnv* env, jclass) {
    return env->NewStringUTF(g_lobbyError.c_str());
}

JNIEXPORT jstring JNICALL
Java_orbital_net_EosBridge_nativeLobbyOwner(JNIEnv* env, jclass) {
    EOS_HLobbyDetails details = copyLobbyDetails();
    if (!details) return env->NewStringUTF("");

    EOS_LobbyDetails_GetLobbyOwnerOptions opts = {};
    opts.ApiVersion = EOS_LOBBYDETAILS_GETLOBBYOWNER_API_LATEST;
    std::string owner = puidToStr(EOS_LobbyDetails_GetLobbyOwner(details, &opts));
    EOS_LobbyDetails_Release(details);
    return env->NewStringUTF(owner.c_str());
}

JNIEXPORT jobjectArray JNICALL
Java_orbital_net_EosBridge_nativeLobbyMembers(JNIEnv* env, jclass) {
    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) return nullptr;

    EOS_HLobbyDetails details = copyLobbyDetails();
    if (!details) return env->NewObjectArray(0, stringClass, nullptr);

    EOS_LobbyDetails_GetMemberCountOptions countOpts = {};
    countOpts.ApiVersion = EOS_LOBBYDETAILS_GETMEMBERCOUNT_API_LATEST;
    uint32_t count = EOS_LobbyDetails_GetMemberCount(details, &countOpts);
    if (count > 64) count = 64;

    jobjectArray result = env->NewObjectArray(static_cast<jsize>(count), stringClass, nullptr);
    EOS_LobbyDetails_GetMemberByIndexOptions memberOpts = {};
    memberOpts.ApiVersion = EOS_LOBBYDETAILS_GETMEMBERBYINDEX_API_LATEST;
    for (uint32_t i = 0; i < count; ++i) {
        memberOpts.MemberIndex = i;
        std::string puid = puidToStr(EOS_LobbyDetails_GetMemberByIndex(details, &memberOpts));
        env->SetObjectArrayElement(result, static_cast<jsize>(i), env->NewStringUTF(puid.c_str()));
    }

    EOS_LobbyDetails_Release(details);
    return result;
}

JNIEXPORT jint JNICALL
Java_orbital_net_EosBridge_nativeLobbyMaxMembers(JNIEnv*, jclass) {
    EOS_HLobbyDetails details = copyLobbyDetails();
    if (!details) return 0;

    EOS_LobbyDetails_CopyInfoOptions infoOpts = {};
    infoOpts.ApiVersion = EOS_LOBBYDETAILS_COPYINFO_API_LATEST;
    EOS_LobbyDetails_Info* info = nullptr;
    jint maxMembers = 0;
    if (EOS_LobbyDetails_CopyInfo(details, &infoOpts, &info) == EOS_EResult::EOS_Success && info) {
        maxMembers = static_cast<jint>(info->MaxMembers);
        EOS_LobbyDetails_Info_Release(info);
    }

    EOS_LobbyDetails_Release(details);
    return maxMembers;
}

} // extern "C"

#endif // ORBITAL_EOS_UNAVAILABLE
