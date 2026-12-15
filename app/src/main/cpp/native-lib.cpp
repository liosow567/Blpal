#include <jni.h>
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>
#include <algorithm>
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

// ============================================================================
// 性能热点原生化：以下方法复刻 Kotlin 侧语义，供热路径直接调用。
// 每个方法在 Kotlin 侧均有 try/catch →  Kotlin 兜底，native 不可用时功能不受影响。
// ============================================================================

/**
 * 逐像素差帧：返回 [0,1] 的画面变化率。复刻 AmbientFrameAnalyzer.analyze 的 difference。
 */
JNIEXPORT jfloat JNICALL
Java_com_android_purebilibili_core_nativebridge_NativeCore_nativeFrameDifference(
        JNIEnv *env, jclass, jintArray aArr, jintArray bArr) {
    jsize n = env->GetArrayLength(aArr);
    if (n <= 0 || n != env->GetArrayLength(bArr)) return 0.0f;
    jint *a = env->GetIntArrayElements(aArr, nullptr);
    jint *b = env->GetIntArrayElements(bArr, nullptr);
    uint64_t diff = 0;
    for (jsize i = 0; i < n; ++i) {
        uint32_t pa = (uint32_t) a[i], pb = (uint32_t) b[i];
        diff += (uint32_t) std::abs((int) ((pa >> 16) & 255) - (int) ((pb >> 16) & 255));
        diff += (uint32_t) std::abs((int) ((pa >> 8) & 255) - (int) ((pb >> 8) & 255));
        diff += (uint32_t) std::abs((int) (pa & 255) - (int) (pb & 255));
    }
    env->ReleaseIntArrayElements(aArr, a, JNI_ABORT);
    env->ReleaseIntArrayElements(bArr, b, JNI_ABORT);
    double denom = (double) n * 3.0 * 255.0;
    return denom > 0 ? (jfloat) ((double) diff / denom) : 0.0f;
}

/**
 * 可分离高斯模糊（13-tap × 3 通道 × 2 遍），复刻 AmbientFrameAnalyzer.blur。
 * 播放中每 125ms 调用；C++ 避免 Kotlin 的 FloatArray coerceIn 与装箱开销。
 */
JNIEXPORT jintArray JNICALL
Java_com_android_purebilibili_core_nativebridge_NativeCore_nativeGaussianBlur(
        JNIEnv *env, jclass, jintArray pixelsArr,
        jint width, jint height, jint left, jint top, jint right, jint bottom) {
    jsize n = env->GetArrayLength(pixelsArr);
    if (n <= 0 || width <= 0 || height <= 0) return nullptr;
    jint *pixels = env->GetIntArrayElements(pixelsArr, nullptr);

    float kernel[13];
    float ksum = 0.0f;
    for (int i = 0; i < 13; ++i) {
        float d = (float) (i - 6);
        kernel[i] = std::exp(-(d * d) / 18.0f);
        ksum += kernel[i];
    }
    for (int i = 0; i < 13; ++i) kernel[i] /= ksum;

    int cl = left < 0 ? 0 : left;
    int ct = top < 0 ? 0 : top;
    int cr = right > width ? width : right;
    int cb = bottom > height ? height : bottom;
    if (cr <= cl) cr = cl + 1;
    if (cb <= ct) cb = ct + 1;
    if (cr > width) cr = width;
    if (cb > height) cb = height;

    std::vector<float> horizontal((size_t) n * 3);
    for (int y = 0; y < height; ++y) {
        int sy = y < ct ? ct : (y >= cb ? cb - 1 : y);
        for (int x = 0; x < width; ++x) {
            size_t base = ((size_t) y * width + x) * 3;
            for (int c = 0; c < 3; ++c) {
                float value = 0.0f;
                int shift = c * 8;
                for (int k = -6; k <= 6; ++k) {
                    int sx = x + k;
                    if (sx < cl) sx = cl;
                    else if (sx >= cr) sx = cr - 1;
                    value += (float) ((((uint32_t) pixels[sy * width + sx]) >> shift) & 255) * kernel[k + 6];
                }
                horizontal[base + c] = value;
            }
        }
    }
    env->ReleaseIntArrayElements(pixelsArr, pixels, JNI_ABORT);

    jintArray out = env->NewIntArray(n);
    jint *o = env->GetIntArrayElements(out, nullptr);
    for (jsize i = 0; i < n; ++i) {
        int x = i % width, y = i / width;
        uint32_t color = 0xFF000000u;
        for (int c = 0; c < 3; ++c) {
            float value = 0.0f;
            for (int k = -6; k <= 6; ++k) {
                int sy = y + k;
                if (sy < ct) sy = ct;
                else if (sy >= cb) sy = cb - 1;
                value += horizontal[((size_t) sy * width + x) * 3 + c] * kernel[k + 6];
            }
            int v = (int) std::lround(value);
            if (v < 0) v = 0;
            else if (v > 255) v = 255;
            color |= ((uint32_t) v) << (c * 8);
        }
        o[i] = (jint) color;
    }
    env->ReleaseIntArrayElements(out, o, 0);
    return out;
}

/**
 * 字节数组 → 小写十六进制字符串。复刻 ByteArray.toHex（String.format("%02x") 是热点）。
 */
JNIEXPORT jstring JNICALL
Java_com_android_purebilibili_core_nativebridge_NativeCore_nativeBytesToHex(
        JNIEnv *env, jclass, jbyteArray arr) {
    if (arr == nullptr) return env->NewStringUTF("");
    jsize n = env->GetArrayLength(arr);
    jbyte *bytes = env->GetByteArrayElements(arr, nullptr);
    static const char H[] = "0123456789abcdef";
    std::string out;
    out.resize((size_t) n * 2);
    for (jsize i = 0; i < n; ++i) {
        uint8_t v = (uint8_t) bytes[i];
        out[(size_t) i * 2] = H[v >> 4];
        out[(size_t) i * 2 + 1] = H[v & 15];
    }
    env->ReleaseByteArrayElements(arr, bytes, JNI_ABORT);
    return env->NewStringUTF(out.c_str());
}

/**
 * 黑边检测：返回 int[5] = {left, top, right, bottom, centerAvg}。
 * 复刻 AmbientFrameAnalyzer.analyze 的 crop 候选检测（跨帧 agreements 状态仍留 Kotlin）。
 */
JNIEXPORT jintArray JNICALL
Java_com_android_purebilibili_core_nativebridge_NativeCore_nativeDetectCrop(
        JNIEnv *env, jclass, jintArray pixelsArr, jint width, jint height) {
    jintArray out = env->NewIntArray(5);
    jsize n = env->GetArrayLength(pixelsArr);
    if (n <= 0 || width <= 0 || height <= 0) {
        jint z[5] = {0, 0, 0, 0, 0};
        env->SetIntArrayRegion(out, 0, 5, z);
        return out;
    }
    jint *p = env->GetIntArrayElements(pixelsArr, nullptr);
    auto luma = [&](int x, int y) -> int {
        uint32_t c = (uint32_t) p[y * width + x];
        return (int) ((((c >> 16) & 255) * 54 + ((c >> 8) & 255) * 183 + (c & 255) * 19) / 256);
    };
    long long center = 0;
    int count = 0;
    int cy0 = height / 4, cy1 = height * 3 / 4;
    if (cy1 < cy0 + 1) cy1 = cy0 + 1;
    int cx0 = width / 4, cx1 = width * 3 / 4;
    if (cx1 < cx0 + 1) cx1 = cx0 + 1;
    for (int y = cy0; y < cy1 && y < height; ++y)
        for (int x = cx0; x < cx1 && x < width; ++x) {
            center += luma(x, y);
            count++;
        }
    int centerAvg = count > 0 ? (int) (center / count) : 0;
    int left = 0, top = 0, right = width, bottom = height;
    if (centerAvg > 24) {
        auto darkRow = [&](int y) -> bool {
            int dark = 0;
            for (int x = 0; x < width; ++x) if (luma(x, y) <= 12) dark++;
            return dark >= width * 0.95f;
        };
        auto darkCol = [&](int x) -> bool {
            int dark = 0;
            for (int y = 0; y < height; ++y) if (luma(x, y) <= 12) dark++;
            return dark >= height * 0.95f;
        };
        while (top < height / 5 && darkRow(top)) top++;
        while (height - bottom < height / 5 && darkRow(bottom - 1)) bottom--;
        while (left < width / 5 && darkCol(left)) left++;
        while (width - right < width / 5 && darkCol(right - 1)) right--;
    }
    env->ReleaseIntArrayElements(pixelsArr, p, JNI_ABORT);
    jint r[5] = {left, top, right, bottom, centerAvg};
    env->SetIntArrayRegion(out, 0, 5, r);
    return out;
}

// ============================================================================
// 界面渲染原生化：液态玻璃 / 壁纸可读性采样的 sRGB→线性亮度与分带统计。
// 这些计算在 UI 合成路径上按帧/按壁纸变化触发，Kotlin 侧 Color.luminance() 每次
// 都要走 pow(2.4) 与装箱；这里用 C++ 批量处理，Kotlin 保留等价实现作为兜底。
// ============================================================================

/** 单通道 sRGB → 线性（对齐项目 Kotlin toLinearChannel 的 0.04045 阈值）。 */
static inline float srgbChannelToLinear(float c) {
    return c <= 0.04045f ? c / 12.92f : std::pow((c + 0.055f) / 1.055f, 2.4f);
}

/** 单个 ARGB 像素的相对亮度，BT.709 权重。 */
static inline float argbRelativeLuminance(uint32_t argb) {
    float r = (float) ((argb >> 16) & 255) / 255.0f;
    float g = (float) ((argb >> 8) & 255) / 255.0f;
    float b = (float) (argb & 255) / 255.0f;
    return 0.2126f * srgbChannelToLinear(r) +
           0.7152f * srgbChannelToLinear(g) +
           0.0722f * srgbChannelToLinear(b);
}

/**
 * 批量计算像素平均相对亮度。
 * applyBase=true 时先把每个像素按 baseArgb（不透明）做 source-over 合成，
 * 复刻 WallpaperPaletteStore 的 Color(pixel).compositeOver(baseColor)。
 */
JNIEXPORT jfloat JNICALL
Java_com_android_purebilibili_core_nativebridge_NativeCore_nativeAverageLuminance(
        JNIEnv *env, jclass, jintArray pixelsArr, jint baseArgb, jboolean applyBase) {
    jsize n = env->GetArrayLength(pixelsArr);
    if (n <= 0) return 0.5f;
    jint *pixels = env->GetIntArrayElements(pixelsArr, nullptr);
    const bool blend = applyBase == JNI_TRUE;
    const float br = (float) ((uint32_t) baseArgb >> 16 & 255) / 255.0f;
    const float bg = (float) ((uint32_t) baseArgb >> 8 & 255) / 255.0f;
    const float bb = (float) ((uint32_t) baseArgb & 255) / 255.0f;
    double total = 0.0;
    for (jsize i = 0; i < n; ++i) {
        uint32_t argb = (uint32_t) pixels[i];
        if (blend) {
            float a = (float) (argb >> 24 & 255) / 255.0f;
            float r = (float) (argb >> 16 & 255) / 255.0f;
            float g = (float) (argb >> 8 & 255) / 255.0f;
            float b = (float) (argb & 255) / 255.0f;
            // source-over：结果仍按不透明输出（base 不透明）
            r = r * a + br * (1.0f - a);
            g = g * a + bg * (1.0f - a);
            b = b * a + bb * (1.0f - a);
            argb = 0xFF000000u |
                   ((uint32_t) (int) std::lround(r * 255.0f) << 16) |
                   ((uint32_t) (int) std::lround(g * 255.0f) << 8) |
                   ((uint32_t) (int) std::lround(b * 255.0f));
        }
        total += argbRelativeLuminance(argb);
    }
    env->ReleaseIntArrayElements(pixelsArr, pixels, JNI_ABORT);
    float avg = (float) (total / n);
    return avg < 0.0f ? 0.0f : (avg > 1.0f ? 1.0f : avg);
}

/**
 * 亮度分带统计：返回 float[3] = {low(10%), mean, high(90%)}。
 * 复刻 WallpaperPaletteStore 对 luminances 排序后取 0.1 / average / 0.9 分位。
 */
JNIEXPORT jfloatArray JNICALL
Java_com_android_purebilibili_core_nativebridge_NativeCore_nativeLuminanceBands(
        JNIEnv *env, jclass, jintArray pixelsArr, jint baseArgb, jboolean applyBase) {
    jfloatArray out = env->NewFloatArray(3);
    jsize n = env->GetArrayLength(pixelsArr);
    if (n <= 0) {
        float z[3] = {0.5f, 0.5f, 0.5f};
        env->SetFloatArrayRegion(out, 0, 3, z);
        return out;
    }
    jint *pixels = env->GetIntArrayElements(pixelsArr, nullptr);
    const bool blend = applyBase == JNI_TRUE;
    const float br = (float) ((uint32_t) baseArgb >> 16 & 255) / 255.0f;
    const float bg = (float) ((uint32_t) baseArgb >> 8 & 255) / 255.0f;
    const float bb = (float) ((uint32_t) baseArgb & 255) / 255.0f;
    std::vector<float> values;
    values.reserve((size_t) n);
    double sum = 0.0;
    for (jsize i = 0; i < n; ++i) {
        uint32_t argb = (uint32_t) pixels[i];
        if (blend) {
            float a = (float) (argb >> 24 & 255) / 255.0f;
            float r = (float) (argb >> 16 & 255) / 255.0f;
            float g = (float) (argb >> 8 & 255) / 255.0f;
            float b = (float) (argb & 255) / 255.0f;
            r = r * a + br * (1.0f - a);
            g = g * a + bg * (1.0f - a);
            b = b * a + bb * (1.0f - a);
            argb = 0xFF000000u |
                   ((uint32_t) (int) std::lround(r * 255.0f) << 16) |
                   ((uint32_t) (int) std::lround(g * 255.0f) << 8) |
                   ((uint32_t) (int) std::lround(b * 255.0f));
        }
        float lum = argbRelativeLuminance(argb);
        values.push_back(lum);
        sum += lum;
    }
    env->ReleaseIntArrayElements(pixelsArr, pixels, JNI_ABORT);
    std::sort(values.begin(), values.end());
    float mean = (float) (sum / n);
    float low = values[(size_t) (((size_t) (n - 1) * 10) / 100)];
    float high = values[(size_t) (((size_t) (n - 1) * 90) / 100)];
    float r[3] = {low, mean, high};
    env->SetFloatArrayRegion(out, 0, 3, r);
    return out;
}

/**
 * 批量统计 ARGB 像素的 RGB 各通道极值（壁纸背景色边界热路径）。
 * 返回 6 个 int：{minR, minG, minB, maxR, maxG, maxB}。
 * 相比 Kotlin 逐像素 Color.red/green/blue（三次掩码 + 三次方法调用），
 * C++ 单次位运算即可完成，低端机取色路径开销显著下降。
 */
JNIEXPORT jintArray JNICALL
Java_com_android_purebilibili_core_nativebridge_NativeCore_nativeColorBounds(
        JNIEnv *env, jclass, jintArray pixelsArr) {
    jsize n = env->GetArrayLength(pixelsArr);
    jintArray out = env->NewIntArray(6);
    if (out == nullptr) return nullptr;
    jint result[6] = {255, 255, 255, 0, 0, 0};
    if (n <= 0) {
        env->SetIntArrayRegion(out, 0, 6, result);
        return out;
    }
    jint *pixels = env->GetIntArrayElements(pixelsArr, nullptr);
    if (pixels == nullptr) {
        env->SetIntArrayRegion(out, 0, 6, result);
        return out;
    }
    int minR = 255, minG = 255, minB = 255;
    int maxR = 0, maxG = 0, maxB = 0;
    for (jsize i = 0; i < n; ++i) {
        uint32_t p = (uint32_t) pixels[i];
        int r = (int) (p >> 16 & 255);
        int g = (int) (p >> 8 & 255);
        int b = (int) (p & 255);
        if (r < minR) minR = r;
        if (g < minG) minG = g;
        if (b < minB) minB = b;
        if (r > maxR) maxR = r;
        if (g > maxG) maxG = g;
        if (b > maxB) maxB = b;
    }
    env->ReleaseIntArrayElements(pixelsArr, pixels, JNI_ABORT);
    result[0] = minR; result[1] = minG; result[2] = minB;
    result[3] = maxR; result[4] = maxG; result[5] = maxB;
    env->SetIntArrayRegion(out, 0, 6, result);
    return out;
}

} // extern "C"
