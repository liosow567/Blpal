#include <jni.h>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <android/log.h>

#define LOG_TAG "blpal-native"
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

extern "C" {

/**
 * 返回 native 引擎版本，用于验证 .so 是否成功加载。
 */
JNIEXPORT jstring JNICALL
Java_com_android_purebilibili_core_nativebridge_GameMath_nativeVersion(JNIEnv *env, jclass) {
    return env->NewStringUTF("blpal-game-math-v1");
}

/**
 * 离线收益结算（核心计算热点）。
 *
 * 放置游戏里产能随时间指数增长，需要按秒做离散复利积分。离线可达数万秒，
 * JS 逐秒循环在低端设备上会卡住 UI；这里用 C++ 分段积分，速度快一个数量级。
 *
 * @param elapsedSec 离线秒数
 * @param levels     各产能建筑等级
 * @param rates      各建筑每秒基础产出
 * @param growths    各建筑每级产出增长系数（如 1.15）
 * @param globalMult 全局倍率（星系跃迁加成等）
 * @return 离线期间总产出
 */
JNIEXPORT jdouble JNICALL
Java_com_android_purebilibili_core_nativebridge_GameMath_computeOffline(
        JNIEnv *env, jclass,
        jlong elapsedSec,
        jintArray levels,
        jdoubleArray rates,
        jdoubleArray growths,
        jdouble globalMult) {
    if (elapsedSec <= 0) return 0.0;

    jsize n = env->GetArrayLength(levels);
    if (n <= 0) return 0.0;

    jint *lv = env->GetIntArrayElements(levels, nullptr);
    jdouble *rt = env->GetDoubleArrayElements(rates, nullptr);
    jdouble *gr = env->GetDoubleArrayElements(growths, nullptr);

    // 每秒总基础产出 = Σ rate * growth^level（仅统计已解锁建筑，0 级不产出）
    double basePerSec = 0.0;
    for (jsize i = 0; i < n; ++i) {
        int l = lv[i];
        if (l <= 0) continue;  // 未解锁的建筑不产出
        double g = gr[i] > 1.0 ? gr[i] : 1.0;
        basePerSec += rt[i] * std::pow(g, (double) l);
    }
    basePerSec *= (globalMult > 0 ? globalMult : 1.0);

    // 离散复利：产能每秒按 productivityGrowth 增长，用闭式解避免逐秒循环。
    // 逐秒增长因子 1.0006（约每 20 分钟翻倍），上限用双曲正切式饱和防止溢出。
    const double perSecGrowth = 1.0006;
    double seconds = (double) elapsedSec;
    double total;
    if (std::fabs(perSecGrowth - 1.0) < 1e-12) {
        total = basePerSec * seconds;
    } else {
        // 等比数列求和：base * (q^t - 1) / (q - 1)
        // 当 t 很大时 q^t 可能溢出，改用对数域稳定计算并施加软上限。
        double exponent = seconds * std::log(perSecGrowth);
        if (exponent > 40.0) {
            // 饱和：限制在 base * 常数，避免 Infinity 破坏存档
            total = basePerSec * 2.5e6;
        } else {
            double qt = std::exp(exponent);
            total = basePerSec * (qt - 1.0) / (perSecGrowth - 1.0);
        }
    }

    env->ReleaseIntArrayElements(levels, lv, JNI_ABORT);
    env->ReleaseDoubleArrayElements(rates, rt, JNI_ABORT);
    env->ReleaseDoubleArrayElements(growths, gr, JNI_ABORT);

    return total;
}

/**
 * 升级成本曲线：cost = baseCost * growth^level，向上取整。
 * 放在 native 是为了与离线结算共用同一套数值口径，避免两端漂移。
 */
JNIEXPORT jdouble JNICALL
Java_com_android_purebilibili_core_nativebridge_GameMath_upgradeCost(
        JNIEnv *, jclass,
        jdouble baseCost, jdouble growth, jint level) {
    double g = growth > 1.0 ? growth : 1.0;
    int l = level > 0 ? level : 0;
    return std::ceil(baseCost * std::pow(g, (double) l));
}

/**
 * 星系跃迁（转生）收益：基于累计资源的幂律，带递减。
 * gain = floor(k * pow(total, 0.55))
 */
JNIEXPORT jdouble JNICALL
Java_com_android_purebilibili_core_nativebridge_GameMath_prestigeGain(
        JNIEnv *, jclass, jdouble totalResources) {
    if (totalResources <= 0) return 0.0;
    double gain = 1.2 * std::pow(totalResources, 0.55);
    return std::floor(gain);
}

/**
 * 存档校验和（FNV-1a 64 位），用于检测存档被篡改或损坏。
 */
JNIEXPORT jlong JNICALL
Java_com_android_purebilibili_core_nativebridge_GameMath_archiveChecksum(
        JNIEnv *env, jclass, jstring data) {
    if (data == nullptr) return 0;
    const char *chars = env->GetStringUTFChars(data, nullptr);
    if (chars == nullptr) return 0;

    uint64_t hash = 14695981039346656037ULL;
    const uint64_t prime = 1099511628211ULL;
    for (const char *p = chars; *p != '\0'; ++p) {
        hash ^= (uint8_t) (*p);
        hash *= prime;
    }
    env->ReleaseStringUTFChars(data, chars);
    return (jlong) hash;
}

/**
 * 批量数值模拟压力测试：连续迭代计算，用于验证 native 引擎在高负载下稳定。
 * 返回迭代结果，供单元测试比对。
 */
JNIEXPORT jdouble JNICALL
Java_com_android_purebilibili_core_nativebridge_GameMath_stressSimulate(
        JNIEnv *, jclass, jint iterations) {
    double acc = 0.0;
    for (int i = 0; i < iterations; ++i) {
        acc += std::sqrt((double) i) * 1.000001;
    }
    return acc;
}

} // extern "C"
