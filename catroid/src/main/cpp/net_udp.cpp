#include <jni.h>
#include <string>
#include <vector>
#include <deque>
#include <mutex>
#include <thread>
#include <atomic>
#include <chrono>
#include <cstring>
#include <cstdlib>
#include <unistd.h>
#include <sys/socket.h>
#include <netinet/in.h>
#include <arpa/inet.h>
#include <sys/select.h>
#include <android/log.h>

#define LOG_TAG "net_udp"

namespace {

const char *PING_PREFIX = "PING:";
const char *PONG_PREFIX = "PONG:";
const char U_PREFIX = 'U';
const int MAX_DATAGRAM = 8192;
const int MAX_QUEUE = 200;

struct Message {
    long seq;
    std::string text;
    std::string fromIp;
    int fromPort;
};

struct Endpoint {
    int fd = -1;
    int boundPort = -1;
    std::string peerIp;
    int peerPort = -1;
    std::atomic<bool> running{false};
    std::atomic<bool> recvActive{false};
    std::atomic<bool> destroyed{false};
    std::thread recvThread;
    bool recvThreadStarted = false;
    std::mutex mutex;
    std::deque<Message> queue;
    long lastSeq = -2;
    std::string lastText;
    std::string lastIp;
    int lastPort = -1;
    long sendSeq = 0;
};

std::mutex g_mutex;
std::vector<Endpoint *> g_endpoints;

Endpoint *fromHandle(jlong handle) {
    return reinterpret_cast<Endpoint *>(handle);
}

std::string jstringToString(JNIEnv *env, jstring value) {
    if (!value) {
        return std::string();
    }
    const char *chars = env->GetStringUTFChars(value, nullptr);
    std::string result(chars ? chars : "");
    if (chars) {
        env->ReleaseStringUTFChars(value, chars);
    }
    return result;
}

bool startsWith(const std::string &value, const char *prefix) {
    size_t len = strlen(prefix);
    return value.size() >= len && value.compare(0, len, prefix) == 0;
}

int makeSocket() {
    int fd = socket(AF_INET, SOCK_DGRAM, 0);
    if (fd < 0) {
        return -1;
    }
    int broadcast = 1;
    setsockopt(fd, SOL_SOCKET, SO_BROADCAST, &broadcast, sizeof(broadcast));
    return fd;
}

bool parseAddr(const std::string &ip, int port, sockaddr_in &addr) {
    addr = sockaddr_in{};
    addr.sin_family = AF_INET;
    addr.sin_port = htons(static_cast<uint16_t>(port));
    return inet_pton(AF_INET, ip.c_str(), &addr.sin_addr) == 1;
}

bool sendRaw(int fd, const std::string &ip, int port, const std::string &data) {
    if (data.size() > static_cast<size_t>(MAX_DATAGRAM)) {
        return false;
    }
    sockaddr_in addr{};
    if (!parseAddr(ip, port, addr)) {
        return false;
    }
    ssize_t sent = sendto(fd, data.data(), data.size(), 0,
            reinterpret_cast<sockaddr *>(&addr), sizeof(addr));
    return sent == static_cast<ssize_t>(data.size());
}

void pushMessage(Endpoint *endpoint, long seq, const std::string &text,
        const std::string &fromIp, int fromPort) {
    std::lock_guard<std::mutex> lock(endpoint->mutex);
    if (seq >= 0 && seq == endpoint->lastSeq && text == endpoint->lastText &&
            fromIp == endpoint->lastIp && fromPort == endpoint->lastPort) {
        return;
    }
    endpoint->lastSeq = seq;
    endpoint->lastText = text;
    endpoint->lastIp = fromIp;
    endpoint->lastPort = fromPort;
    Message message{seq, text, fromIp, fromPort};
    endpoint->queue.push_back(std::move(message));
    while (endpoint->queue.size() > static_cast<size_t>(MAX_QUEUE)) {
        endpoint->queue.pop_front();
    }
}

void recvLoop(Endpoint *endpoint) {
    std::vector<char> buffer(MAX_DATAGRAM);
    while (!endpoint->destroyed.load()) {
        if (!endpoint->recvActive.load()) {
            std::this_thread::sleep_for(std::chrono::milliseconds(10));
            continue;
        }
        int fd = endpoint->fd;
        if (fd < 0) {
            std::this_thread::sleep_for(std::chrono::milliseconds(10));
            continue;
        }
        fd_set readSet;
        FD_ZERO(&readSet);
        FD_SET(fd, &readSet);
        timeval timeout{};
        timeout.tv_sec = 0;
        timeout.tv_usec = 100000;
        int ready = select(fd + 1, &readSet, nullptr, nullptr, &timeout);
        if (!endpoint->recvActive.load() || endpoint->destroyed.load() || endpoint->fd != fd) {
            continue;
        }
        if (ready <= 0) {
            continue;
        }
        sockaddr_in sender{};
        socklen_t senderLen = sizeof(sender);
        ssize_t received = recvfrom(fd, buffer.data(), buffer.size(), 0,
                reinterpret_cast<sockaddr *>(&sender), &senderLen);
        if (received <= 0) {
            continue;
        }
        std::string text(buffer.data(), static_cast<size_t>(received));
        if (text.empty()) {
            continue;
        }
        char ipText[INET_ADDRSTRLEN]{0};
        inet_ntop(AF_INET, &sender.sin_addr, ipText, sizeof(ipText));
        std::string fromIp(ipText);
        int fromPort = ntohs(sender.sin_port);
        long seq = -1;
        std::string payload = text;
        if (!text.empty() && text[0] == U_PREFIX) {
            size_t cut = text.find(':', 1);
            if (cut != std::string::npos && cut > 1) {
                char *end = nullptr;
                long parsed = strtol(text.c_str() + 1, &end, 10);
                if (end && static_cast<size_t>(end - text.c_str()) == cut) {
                    seq = parsed;
                    payload = text.substr(cut + 1);
                }
            }
        }
        if (startsWith(payload, PING_PREFIX)) {
            std::string reply = std::string(PONG_PREFIX) + payload.substr(strlen(PING_PREFIX));
            sendRaw(fd, fromIp, fromPort, reply);
            continue;
        }
        pushMessage(endpoint, seq, payload, fromIp, fromPort);
    }
}

void closeFdLocked(Endpoint *endpoint) {
    if (endpoint->fd >= 0) {
        close(endpoint->fd);
        endpoint->fd = -1;
    }
    endpoint->boundPort = -1;
}

bool ensureRecvThreadLocked(Endpoint *endpoint) {
    if (endpoint->recvThreadStarted) {
        return true;
    }
    try {
        endpoint->recvThread = std::thread(recvLoop, endpoint);
        endpoint->recvThreadStarted = true;
        return true;
    } catch (...) {
        return false;
    }
}

void resetDedupLocked(Endpoint *endpoint) {
    endpoint->lastSeq = -2;
    endpoint->lastText.clear();
    endpoint->lastIp.clear();
    endpoint->lastPort = -1;
}

}

extern "C" {

jlong Java_org_catrobat_catroid_content_UdpNative_nativeCreate(JNIEnv *env, jobject) {
    Endpoint *endpoint = new Endpoint();
    std::lock_guard<std::mutex> lock(g_mutex);
    g_endpoints.push_back(endpoint);
    return reinterpret_cast<jlong>(endpoint);
}

void Java_org_catrobat_catroid_content_UdpNative_nativeDestroy(JNIEnv *env, jobject, jlong handle) {
    Endpoint *endpoint = fromHandle(handle);
    if (!endpoint || endpoint->destroyed.exchange(true)) {
        return;
    }
    endpoint->running.store(false);
    endpoint->recvActive.store(false);
    if (endpoint->recvThread.joinable()) {
        endpoint->recvThread.join();
    }
    {
        std::lock_guard<std::mutex> lock(endpoint->mutex);
        closeFdLocked(endpoint);
    }
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        for (auto it = g_endpoints.begin(); it != g_endpoints.end(); ++it) {
            if (*it == endpoint) {
                g_endpoints.erase(it);
                break;
            }
        }
    }
    delete endpoint;
}

jboolean Java_org_catrobat_catroid_content_UdpNative_nativeStart(JNIEnv *env, jobject, jlong handle, jint port) {
    Endpoint *endpoint = fromHandle(handle);
    if (!endpoint || endpoint->destroyed.load()) {
        return JNI_FALSE;
    }
    if (port < 0 || port > 65535) {
        return JNI_FALSE;
    }
    endpoint->running.store(false);
    endpoint->recvActive.store(false);
    {
        std::lock_guard<std::mutex> lock(endpoint->mutex);
        closeFdLocked(endpoint);
        resetDedupLocked(endpoint);
        int fd = makeSocket();
        if (fd < 0) {
            return JNI_FALSE;
        }
        sockaddr_in addr{};
        addr.sin_family = AF_INET;
        addr.sin_port = htons(static_cast<uint16_t>(port));
        addr.sin_addr.s_addr = htonl(INADDR_ANY);
        if (bind(fd, reinterpret_cast<sockaddr *>(&addr), sizeof(addr)) != 0) {
            close(fd);
            return JNI_FALSE;
        }
        sockaddr_in boundAddr{};
        socklen_t boundLen = sizeof(boundAddr);
        if (getsockname(fd, reinterpret_cast<sockaddr *>(&boundAddr), &boundLen) == 0) {
            endpoint->boundPort = ntohs(boundAddr.sin_port);
        } else {
            endpoint->boundPort = port;
        }
        endpoint->fd = fd;
        endpoint->running.store(true);
        endpoint->recvActive.store(true);
        if (!ensureRecvThreadLocked(endpoint)) {
            endpoint->running.store(false);
            endpoint->recvActive.store(false);
            closeFdLocked(endpoint);
            return JNI_FALSE;
        }
    }
    return JNI_TRUE;
}

void Java_org_catrobat_catroid_content_UdpNative_nativeStop(JNIEnv *env, jobject, jlong handle) {
    Endpoint *endpoint = fromHandle(handle);
    if (!endpoint || endpoint->destroyed.load()) {
        return;
    }
    endpoint->running.store(false);
    endpoint->recvActive.store(false);
    std::lock_guard<std::mutex> lock(endpoint->mutex);
    closeFdLocked(endpoint);
}

void Java_org_catrobat_catroid_content_UdpNative_nativeConnect(JNIEnv *env, jobject, jlong handle,
        jstring ip, jint port) {
    Endpoint *endpoint = fromHandle(handle);
    if (!endpoint || endpoint->destroyed.load()) {
        return;
    }
    std::lock_guard<std::mutex> lock(endpoint->mutex);
    endpoint->peerIp = jstringToString(env, ip);
    endpoint->peerPort = port;
}

void Java_org_catrobat_catroid_content_UdpNative_nativeDisconnectPeer(JNIEnv *env, jobject, jlong handle) {
    Endpoint *endpoint = fromHandle(handle);
    if (!endpoint || endpoint->destroyed.load()) {
        return;
    }
    std::lock_guard<std::mutex> lock(endpoint->mutex);
    endpoint->peerIp.clear();
    endpoint->peerPort = -1;
}

jstring Java_org_catrobat_catroid_content_UdpNative_nativeGetPeerIp(JNIEnv *env, jobject, jlong handle) {
    Endpoint *endpoint = fromHandle(handle);
    std::string ip;
    if (endpoint && !endpoint->destroyed.load()) {
        std::lock_guard<std::mutex> lock(endpoint->mutex);
        ip = endpoint->peerIp;
    }
    return env->NewStringUTF(ip.c_str());
}

jint Java_org_catrobat_catroid_content_UdpNative_nativeGetPeerPort(JNIEnv *env, jobject, jlong handle) {
    Endpoint *endpoint = fromHandle(handle);
    if (!endpoint || endpoint->destroyed.load()) {
        return -1;
    }
    std::lock_guard<std::mutex> lock(endpoint->mutex);
    return endpoint->peerPort;
}

jint Java_org_catrobat_catroid_content_UdpNative_nativeGetBoundPort(JNIEnv *env, jobject, jlong handle) {
    Endpoint *endpoint = fromHandle(handle);
    if (!endpoint || endpoint->destroyed.load()) {
        return -1;
    }
    std::lock_guard<std::mutex> lock(endpoint->mutex);
    return endpoint->boundPort;
}

jboolean Java_org_catrobat_catroid_content_UdpNative_nativeIsRunning(JNIEnv *env, jobject, jlong handle) {
    Endpoint *endpoint = fromHandle(handle);
    if (!endpoint || endpoint->destroyed.load()) {
        return JNI_FALSE;
    }
    return endpoint->running.load() ? JNI_TRUE : JNI_FALSE;
}

jboolean Java_org_catrobat_catroid_content_UdpNative_nativeSendTo(JNIEnv *env, jobject, jlong handle,
        jstring ip, jint port, jstring text) {
    Endpoint *endpoint = fromHandle(handle);
    if (!endpoint || endpoint->destroyed.load()) {
        return JNI_FALSE;
    }
    std::string targetIp = jstringToString(env, ip);
    std::string payload = jstringToString(env, text);
    std::string data;
    data.reserve(payload.size() + 16);
    std::lock_guard<std::mutex> lock(endpoint->mutex);
    if (endpoint->destroyed.load()) {
        return JNI_FALSE;
    }
    endpoint->sendSeq++;
    data.push_back(U_PREFIX);
    data += std::to_string(endpoint->sendSeq);
    data.push_back(':');
    data += payload;
    if (endpoint->fd < 0) {
        endpoint->fd = makeSocket();
        if (endpoint->fd < 0) {
            return JNI_FALSE;
        }
        endpoint->boundPort = -1;
    }
    endpoint->recvActive.store(true);
    endpoint->running.store(true);
    ensureRecvThreadLocked(endpoint);
    bool sent = sendRaw(endpoint->fd, targetIp, port, data);
    if (endpoint->boundPort < 0) {
        sockaddr_in boundAddr{};
        socklen_t boundLen = sizeof(boundAddr);
        if (getsockname(endpoint->fd, reinterpret_cast<sockaddr *>(&boundAddr), &boundLen) == 0) {
            endpoint->boundPort = ntohs(boundAddr.sin_port);
        }
    }
    return sent ? JNI_TRUE : JNI_FALSE;
}

jboolean Java_org_catrobat_catroid_content_UdpNative_nativeSendToPeer(JNIEnv *env, jobject, jlong handle,
        jstring text) {
    Endpoint *endpoint = fromHandle(handle);
    if (!endpoint || endpoint->destroyed.load()) {
        return JNI_FALSE;
    }
    std::string peerIp;
    int peerPort = -1;
    {
        std::lock_guard<std::mutex> lock(endpoint->mutex);
        peerIp = endpoint->peerIp;
        peerPort = endpoint->peerPort;
    }
    if (peerIp.empty() || peerPort < 0) {
        return JNI_FALSE;
    }
    return Java_org_catrobat_catroid_content_UdpNative_nativeSendTo(env, nullptr, handle,
            env->NewStringUTF(peerIp.c_str()), peerPort, text);
}

jobjectArray Java_org_catrobat_catroid_content_UdpNative_nativeDrain(JNIEnv *env, jobject, jlong handle) {
    Endpoint *endpoint = fromHandle(handle);
    jclass messageClass = env->FindClass("org/catrobat/catroid/content/UdpMessage");
    if (!messageClass) {
        return nullptr;
    }
    jmethodID constructor = env->GetMethodID(messageClass, "<init>", "(JLjava/lang/String;Ljava/lang/String;I)V");
    if (!constructor) {
        return nullptr;
    }
    std::vector<Message> taken;
    if (endpoint && !endpoint->destroyed.load()) {
        std::lock_guard<std::mutex> lock(endpoint->mutex);
        taken.assign(endpoint->queue.begin(), endpoint->queue.end());
        endpoint->queue.clear();
    }
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(taken.size()), messageClass, nullptr);
    if (!result) {
        return nullptr;
    }
    for (size_t i = 0; i < taken.size(); i++) {
        jstring text = env->NewStringUTF(taken[i].text.c_str());
        jstring fromIp = env->NewStringUTF(taken[i].fromIp.c_str());
        jobject item = env->NewObject(messageClass, constructor,
                static_cast<jlong>(taken[i].seq), text, fromIp, static_cast<jint>(taken[i].fromPort));
        env->SetObjectArrayElement(result, static_cast<jsize>(i), item);
        env->DeleteLocalRef(item);
        env->DeleteLocalRef(text);
        env->DeleteLocalRef(fromIp);
    }
    return result;
}

}
