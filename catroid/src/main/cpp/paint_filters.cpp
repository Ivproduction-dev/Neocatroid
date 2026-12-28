#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#if defined(__aarch64__)
#include <arm_neon.h>
#endif

namespace {
using Pixel = uint32_t;
#if defined(__clang__)
using Channels = uint32_t __attribute__((ext_vector_type(4)));
#else
using Channels = uint32_t __attribute__((vector_size(16)));
#endif

class Words {
    JNIEnv* env;
    jintArray array;
    int mode;
public:
    jint* data;
    Words(JNIEnv* e, jintArray a, bool write = false) : env(e), array(a), mode(write ? 0 : JNI_ABORT),
        data(e->ExceptionCheck() ? nullptr : e->GetIntArrayElements(a, nullptr)) {}
    ~Words() { if (data) env->ReleaseIntArrayElements(array, data, mode); }
    Pixel* pixels() const { return reinterpret_cast<Pixel*>(data); }
};

inline Channels weighted(Pixel p) {
    const Pixel a = p >> 24;
    return Channels{1u, p >> 16 & 255u, p >> 8 & 255u, p & 255u} * a;
}

inline Channels load(const Pixel* p) {
    Channels value;
    std::memcpy(&value, p, sizeof(value));
    return value;
}

inline Pixel average(Channels sum, unsigned count) {
    const unsigned alpha = sum[0];
    if (!alpha) return 0;
    return ((alpha + count / 2) / count << 24) | ((sum[1] + alpha / 2) / alpha << 16) |
           ((sum[2] + alpha / 2) / alpha << 8) | ((sum[3] + alpha / 2) / alpha);
}

enum Parameter {
    ToneAlpha, NoiseMode, NoiseAmount, NoiseSize, NoiseDensity, NoiseSeed,
    RgbShift, Interference, Scanlines, GlitchSeed, Shape, Tint, CenterX, CenterY,
    Radius, Softness, Strength, Inverted, Overlay, Coverage, ParameterCount
};
enum CoverageMode { Legacy = 0, Drawing = 1, Canvas = 2 };

float asFloat(jint bits) {
    float value;
    std::memcpy(&value, &bits, sizeof(value));
    return value;
}

inline Pixel sample(int x, int y, int seed) {
    Pixel bits = x * 374761393u + y * 668265263u + seed * 1442695041u;
    bits = (bits ^ (bits >> 13)) * 1274126177u;
    return bits ^ (bits >> 16);
}

inline int red(Pixel p) { return (p >> 16) & 255; }
inline int green(Pixel p) { return (p >> 8) & 255; }
inline int blue(Pixel p) { return p & 255; }

inline Pixel rgb(Pixel p, int r, int g, int b) {
    return (p & 0xff000000u) | (std::clamp(r, 0, 255) << 16) |
           (std::clamp(g, 0, 255) << 8) | std::clamp(b, 0, 255);
}

inline Pixel blend(Pixel p, Pixel tint, int alpha) {
    const int keep = 255 - alpha;
    return rgb(p, (red(p) * keep + red(tint) * alpha + 127) / 255,
                  (green(p) * keep + green(tint) * alpha + 127) / 255,
                  (blue(p) * keep + blue(tint) * alpha + 127) / 255);
}

inline Pixel grain(Pixel p, Pixel bits, const jint* params) {
    if (int(bits >> 24) * 100 >= params[NoiseDensity] * 256) return p;
    const int r = blue(bits) - 128, g = green(bits) - 128, b = red(bits) - 128;
    const int amount = params[NoiseAmount];
    if (!(p >> 24)) {
        const Pixel alpha = Pixel(amount * 2) << 24;
        if (params[NoiseMode] == 2) return rgb(alpha, r + 128, g + 128, b + 128);
        const int gray = params[NoiseMode] == 0 ? (r + g + b + 384) / 3 : r + 128;
        return rgb(alpha, gray, gray, gray);
    }
    if (params[NoiseMode] == 2) {
        return rgb(p, red(p) + r * amount / 100, green(p) + g * amount / 100, blue(p) + b * amount / 100);
    }
    const int light = (red(p) + green(p) + blue(p)) / 3;
    const int delta = params[NoiseMode] == 1 ? r * amount / 100 :
        params[Coverage] == Legacy ? (r + g + b) * amount * (160 - std::abs(128 - light)) / 32000 :
        (r + g + b) * amount / 150;
    return rgb(p, red(p) + delta, green(p) + delta, blue(p) + delta);
}

inline Pixel tintPixel(Pixel p, int alpha, const jint* params) {
    const Pixel tint = params[Tint];
    if (params[Overlay]) return (Pixel(alpha) << 24) | (tint & 0xffffff);
    const int background = p >> 24;
    if (params[Coverage] != Canvas || background == 255) return background ? blend(p, tint, alpha) : p;
    // Match ColorUtils.compositeColors for a partially transparent destination.
    const int out = 255 - (255 - background) * (255 - alpha) / 255;
    if (!out) return 0;
    const auto channel = [&](int src, int dst) {
        return (255 * src * alpha + dst * background * (255 - alpha)) / (out * 255);
    };
    return rgb(Pixel(out) << 24, channel(red(tint), red(p)), channel(green(tint), green(p)), channel(blue(tint), blue(p)));
}

inline int vignetteAlpha(int x, float dy, int width, int height, const jint* params) {
    const float dx = std::abs(x + 0.5f - asFloat(params[CenterX])) * 2.f;
    const float nx = dx / width, ny = dy / height;
    float distance;
    switch (params[Shape]) {
        case 1: distance = std::sqrt(dx * dx + dy * dy) / std::min(width, height); break;
        case 2: distance = std::max(nx, ny); break;
        default: distance = std::sqrt(nx * nx + ny * ny);
    }
    const float t = std::clamp((distance - asFloat(params[Radius])) / asFloat(params[Softness]), 0.f, 1.f);
    const float fade = t * t * (3.f - 2.f * t);
    return std::lround(asFloat(params[Strength]) * (params[Inverted] ? 1.f - fade : fade));
}

void vignetteRow(Pixel* row, int width, int height, int y, const jint* params) {
    const float dy = std::abs(y + 0.5f - asFloat(params[CenterY])) * 2.f;
    int x = 0;
#if defined(__aarch64__)
    const float32x4_t ny = vdupq_n_f32(dy / height);
    const float32x4_t centers = {0.5f, 1.5f, 2.5f, 3.5f};
    for (; x + 4 <= width; x += 4) {
        const float32x4_t dx = vabsq_f32((centers + float(x)) - asFloat(params[CenterX])) * 2.f;
        float32x4_t distance;
        if (params[Shape] == 1) {
            distance = vsqrtq_f32(dx * dx + dy * dy) / float(std::min(width, height));
        } else {
            const float32x4_t nx = dx / float(width);
            distance = params[Shape] == 2 ? vmaxq_f32(nx, ny) : vsqrtq_f32(nx * nx + ny * ny);
        }
        const auto edge = (distance - asFloat(params[Radius])) / asFloat(params[Softness]);
        const auto t = vminq_f32(vmaxq_f32(edge, vdupq_n_f32(0.f)), vdupq_n_f32(1.f));
        const auto fade = t * t * (3.f - 2.f * t);
        const auto alpha = vcvtaq_u32_f32(asFloat(params[Strength]) * (params[Inverted] ? 1.f - fade : fade));
        if (params[Overlay]) {
            vst1q_u32(row + x, (alpha << 24) | Pixel(params[Tint] & 0xffffff));
        } else {
            const auto p = vld1q_u32(row + x);
            if (params[Coverage] == Canvas && vminvq_u32(p >> 24) != 255) {
                for (int i = 0; i < 4; ++i) row[x + i] = tintPixel(p[i], alpha[i], params);
                continue;
            }
            const auto channel = [&](uint32x4_t value, Pixel tint) {
                const auto sum = (value & 255u) * (255u - alpha) + tint * alpha + 127u;
                return (sum + 1u + (sum >> 8)) >> 8;
            };
            const auto color = (p & 0xff000000u) | (channel(p >> 16, red(params[Tint])) << 16) |
                               (channel(p >> 8, green(params[Tint])) << 8) | channel(p, blue(params[Tint]));
            vst1q_u32(row + x, vbslq_u32(vceqzq_u32(p >> 24), p, color));
        }
    }
#endif
    for (; x < width; ++x) {
        const Pixel alpha = vignetteAlpha(x, dy, width, height, params);
        row[x] = tintPixel(row[x], alpha, params);
    }
}

void filterRow(Pixel* row, int width, int height, int y, const jint* params,
               const Pixel* tone, const jint* shifts, Pixel* scratch) {
    if (params[Overlay]) return vignetteRow(row, width, height, y, params);
    if (params[ToneAlpha] || params[NoiseMode] >= 0) {
        const int size = std::max(1, params[NoiseSize]);
        for (int x = 0; x < width; ++x) {
            Pixel p = row[x];
            if (!(p >> 24) && params[Coverage] != Canvas) continue;
            if (params[ToneAlpha] && (p >> 24)) {
                const int luma = (77 * red(p) + 150 * green(p) + 29 * blue(p)) >> 8;
                p = blend(p, tone[luma], params[ToneAlpha]);
            }
            if (params[NoiseMode] >= 0) p = grain(p, sample(x / size, y / size, params[NoiseSeed]), params);
            row[x] = p;
        }
    }
    const int shift = params[RgbShift];
    if (shift >= 0) {
        std::memcpy(scratch, row, width * sizeof(Pixel));
        const int brightness = y % 2 ? 100 - params[Scanlines] : 100;
        for (int x = 0; x < width; ++x) {
            const Pixel p = row[x];
            if (!(p >> 24) && params[Coverage] != Canvas) continue;
            const int center = x + shifts[y];
            const int delta = (blue(sample(x, y, params[GlitchSeed])) - 128) * params[Interference] / 100;
            const bool moveAlpha = params[Coverage] == Canvas;
            const auto sampleAt = [&](int index) {
                const Pixel value = scratch[std::clamp(index, 0, width - 1)];
                return moveAlpha || (value >> 24) ? value : p;
            };
            const Pixel r = sampleAt(center + shift), g = sampleAt(center), b = sampleAt(center - shift);
            const int alpha = moveAlpha ? std::max({r >> 24, g >> 24, b >> 24}) : p >> 24;
            if (!alpha) {
                row[x] = 0;
                continue;
            }
            const auto channel = [&](Pixel pixel, int value) {
                if (moveAlpha) value = 255 - (255 - value) * int(pixel >> 24) / alpha;
                return value * brightness / 100 + delta;
            };
            row[x] = rgb(Pixel(alpha) << 24, channel(r, red(r)), channel(g, green(g)), channel(b, blue(b)));
        }
    }
    if (params[Shape] >= 0) vignetteRow(row, width, height, y, params);
}
}

extern "C" JNIEXPORT void JNICALL
Java_org_catrobat_catroid_paintroid_tools_effects_NativeFilters_filter(
    JNIEnv* env, jobject, jintArray pixels, jint start, jint width, jint height, jint top, jint rows,
    jintArray parameters, jintArray tone, jintArray shifts, jintArray scratch) {
    if (start < 0 || width <= 0 || top < 0 || rows <= 0 || height < rows || top > height - rows ||
        int64_t(start) + int64_t(width) * rows > env->GetArrayLength(pixels) ||
        env->GetArrayLength(parameters) != ParameterCount) return;
    jint params[ParameterCount];
    env->GetIntArrayRegion(parameters, 0, ParameterCount, params);
    if (env->ExceptionCheck()) return;
    if ((params[ToneAlpha] && env->GetArrayLength(tone) < 256) ||
        (params[RgbShift] >= 0 && (env->GetArrayLength(shifts) < height || env->GetArrayLength(scratch) < width))) return;
    Words palette(env, tone), offsets(env, shifts), line(env, scratch), image(env, pixels, true);
    if (!image.data) return;
    for (int i = 0; i < rows; ++i) {
        filterRow(image.pixels() + start + i * width, width, height, top + i, params,
                  palette.pixels(), offsets.data, line.pixels());
    }
}

extern "C" JNIEXPORT void JNICALL
Java_org_catrobat_catroid_paintroid_tools_effects_NativeFilters_previewBlur(
    JNIEnv* env, jobject, jintArray pixels, jintArray integral, jint width, jint height, jint radius, jboolean rebuild) {
    if (width <= 0 || height <= 0 || radius < 1 || radius > 100 ||
        int64_t(width) * height > env->GetArrayLength(pixels) ||
        (int64_t(width) + 1) * (int64_t(height) + 1) > env->GetArrayLength(integral) / 4) return;
    Words image(env, pixels, true), table(env, integral, rebuild);
    if (!image.data || !table.data) return;
    const int stride = (width + 1) * 4;
    if (rebuild) {
        std::memset(table.data, 0, stride * sizeof(Pixel));
        for (int y = 0; y < height; ++y) {
            Pixel* row = table.pixels() + (y + 1) * stride;
            std::memset(row, 0, sizeof(Channels));
            Channels sum{};
            for (int x = 0; x < width; ++x) {
                sum += weighted(image.pixels()[y * width + x]);
                row += 4;
                const Channels total = sum + load(row - stride);
                std::memcpy(row, &total, sizeof(total));
            }
        }
    }
    for (int y = 0; y < height; ++y) {
        const int top = std::max(0, y - radius), bottom = std::min(height, y + radius + 1);
        const Pixel* above = table.pixels() + top * stride;
        const Pixel* below = table.pixels() + bottom * stride;
        for (int x = 0; x < width; ++x) {
            const int left = std::max(0, x - radius), right = std::min(width, x + radius + 1);
            const Channels sum = load(below + 4 * right) - load(below + 4 * left) -
                                 load(above + 4 * right) + load(above + 4 * left);
            image.pixels()[y * width + x] = average(sum, (right - left) * (bottom - top));
        }
    }
}

extern "C" JNIEXPORT void JNICALL
Java_org_catrobat_catroid_paintroid_tools_effects_NativeFilters_blur(
    JNIEnv* env, jobject, jintArray entering, jintArray leaving, jintArray sums, jintArray output,
    jint stride, jint offset, jint width, jint radius, jint startY, jint rows, jint height) {
    if (width <= 0 || stride < width || offset < 0 || offset > stride - width || radius < 1 || radius > 100 ||
        rows <= 0 || startY < 0 || height < rows || startY > height - rows ||
        int64_t(stride) * rows > env->GetArrayLength(entering) || int64_t(stride) * rows > env->GetArrayLength(leaving) ||
        int64_t(width) * rows > env->GetArrayLength(output) || int64_t(stride) * 4 > env->GetArrayLength(sums)) return;
    Words in(env, entering), out(env, leaving), columns(env, sums, true), dst(env, output, true);
    if (!in.data || !out.data || !columns.data || !dst.data) return;
    for (int i = 0; i < rows; ++i) {
        for (int x = 0; x < stride; ++x) {
            Pixel* p = columns.pixels() + 4 * x;
            const int k = i * stride + x;
            const Channels value = load(p) + weighted(in.pixels()[k]) - weighted(out.pixels()[k]);
            std::memcpy(p, &value, sizeof(value));
        }
        const int y = startY + i;
        const int h = std::min(height, y + radius + 1) - std::max(0, y - radius);
        int first = 0, last = 0;
        Channels sum{};
        for (int x = 0; x < width; ++x) {
            while (last < std::min(stride, offset + x + radius + 1)) sum += load(columns.pixels() + 4 * last++);
            if (first < offset + x - radius) sum -= load(columns.pixels() + 4 * first++);
            dst.pixels()[i * width + x] = average(sum, (last - first) * h);
        }
    }
}
